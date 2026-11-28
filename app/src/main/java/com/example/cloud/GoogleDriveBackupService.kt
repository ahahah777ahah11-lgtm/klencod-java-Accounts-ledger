package com.example.cloud

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed class DriveAuthorizationState {
    data class Authorized(val accessToken: String) : DriveAuthorizationState()
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthorizationState()
    data class Error(val message: String) : DriveAuthorizationState()
}

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

class GoogleDriveBackupService(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val TAG = "DriveBackupService"
        private const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private val SAFE_DRIVE_ID_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    }

    suspend fun requestOrCheckDriveAuthorization(activity: Activity? = null): DriveAuthorizationState {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SCOPE_DRIVE_APPDATA)))
                .build()
            val authClient = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }
            val result = authClient.authorize(request).await()
            val pendingIntent = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && pendingIntent != null ->
                    DriveAuthorizationState.NeedsConsent(pendingIntent)
                !token.isNullOrBlank() ->
                    DriveAuthorizationState.Authorized(token)
                else ->
                    DriveAuthorizationState.Error("Google Drive authorization returned no access token.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Drive authorization check failed: ${e.message}", e)
            DriveAuthorizationState.Error(GoogleAuthHelper.formatGoogleAuthError(activity ?: context, e))
        }
    }

    fun extractTokenFromConsentResult(activity: Activity? = null, data: Intent?): Result<String> {
        return try {
            val authClient = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }
            val authResult = authClient.getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("Google Drive permission was not granted."))
            } else {
                Result.success(token)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(GoogleAuthHelper.formatGoogleAuthError(activity ?: context, e), e))
        }
    }

    suspend fun listBackups(accessToken: String): Result<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode("'appDataFolder' in parents and trashed = false", "UTF-8")
            val fields = URLEncoder.encode("files(id,name,modifiedTime,size)", "UTF-8")
            val orderBy = URLEncoder.encode("modifiedTime desc", "UTF-8")
            val url = "$DRIVE_FILES_URL?spaces=appDataFolder&q=$q&fields=$fields&orderBy=$orderBy&pageSize=20"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(formatDriveHttpError(response.code, body)))
                }
                val root = JSONObject(body)
                val filesArr = root.optJSONArray("files") ?: JSONArray()
                val result = buildList {
                    for (i in 0 until filesArr.length()) {
                        val obj = filesArr.optJSONObject(i) ?: continue
                        add(
                            DriveBackupFile(
                                id = obj.optString("id"),
                                name = obj.optString("name"),
                                modifiedTime = obj.optString("modifiedTime"),
                                sizeBytes = obj.optString("size").toLongOrNull() ?: 0L
                            )
                        )
                    }
                }
                Result.success(result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadOrUpdateBackup(
        accessToken: String,
        fileName: String,
        jsonContent: String
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        try {
            val existingId = listBackups(accessToken).getOrNull()
                ?.firstOrNull { it.name == fileName }
                ?.id

            val metadata = JSONObject().apply {
                put("name", fileName)
                put("mimeType", "application/json")
                if (existingId == null) {
                    put("parents", JSONArray().put("appDataFolder"))
                }
            }.toString()

            val multipartBody = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(
                    metadata.toRequestBody("application/json; charset=UTF-8".toMediaType())
                )
                .addPart(
                    jsonContent.toRequestBody("application/json; charset=UTF-8".toMediaType())
                )
                .build()

            val reqBuilder = Request.Builder()
                .header("Authorization", "Bearer $accessToken")

            val request = if (existingId != null) {
                val safeId = requireSafeDriveFileId(existingId)
                reqBuilder
                    .url("$DRIVE_UPLOAD_URL/$safeId?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .patch(multipartBody)
                    .build()
            } else {
                reqBuilder
                    .url("$DRIVE_UPLOAD_URL?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .post(multipartBody)
                    .build()
            }

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(formatDriveHttpError(response.code, body)))
                }
                val obj = JSONObject(body)
                Result.success(
                    DriveBackupFile(
                        id = obj.optString("id"),
                        name = obj.optString("name", fileName),
                        modifiedTime = obj.optString("modifiedTime"),
                        sizeBytes = obj.optString("size").toLongOrNull() ?: jsonContent.length.toLong()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadBackupJson(accessToken: String, fileId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val safeId = requireSafeDriveFileId(fileId)
            val request = Request.Builder()
                .url("$DRIVE_FILES_URL/$safeId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(formatDriveHttpError(response.code, body)))
                }
                Result.success(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun requireSafeDriveFileId(rawId: String): String {
        val trimmed = rawId.trim()
        require(trimmed.isNotEmpty() && SAFE_DRIVE_ID_REGEX.matches(trimmed) && !trimmed.contains("..")) {
            "Invalid Google Drive file ID"
        }
        return trimmed
    }

    private fun formatDriveHttpError(code: Int, body: String): String {
        val apiMessage = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()
        return if (!apiMessage.isNullOrBlank()) {
            "Google Drive HTTP $code: $apiMessage"
        } else {
            "Google Drive HTTP $code"
        }
    }
}
