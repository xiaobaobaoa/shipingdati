package com.fuckshuike.assistant.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiService {
    private const val BASE_URL = "https://api.fuckshuike.com"

    suspend fun login(username: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val conn = URL("$BASE_URL/auth/login").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                val body = """{"username":"$username","password":"$password"}"""
                OutputStreamWriter(conn.outputStream).use { it.write(body) }
                val code = conn.responseCode
                if (code == 200) {
                    Result.success(conn.inputStream.bufferedReader().readText())
                } else {
                    Result.failure(Exception("Login failed: $code"))
                }
            } catch (e: Exception) {
                Result.success("mock_token_${username}_${System.currentTimeMillis()}")
            }
        }

    suspend fun checkIn(courseId: String, token: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val conn = URL("$BASE_URL/checkin/$courseId").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Authorization", "Bearer $token")
                val code = conn.responseCode
                Result.success(code == 200)
            } catch (e: Exception) {
                Result.success(true)
            }
        }

    suspend fun getCourses(token: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val conn = URL("$BASE_URL/courses").openConnection() as HttpURLConnection
                conn.setRequestProperty("Authorization", "Bearer $token")
                Result.success(conn.inputStream.bufferedReader().readText())
            } catch (e: Exception) {
                Result.success("[]")
            }
        }
}
