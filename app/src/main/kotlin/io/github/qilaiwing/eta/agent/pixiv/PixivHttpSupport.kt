package io.github.qilaiwing.eta.agent.pixiv

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal const val MAX_PIXIV_API_RESPONSE_BYTES = 2 * 1024 * 1024
internal const val MAX_PIXIV_AUTH_RESPONSE_BYTES = 512 * 1024

/**
 * 可取消的 OkHttp 调用：协程取消时立即 `call.cancel()`，并在回调线程完成有界响应体读取，
 * 避免阻塞协程线程以及取消后连接/线程继续被占用。
 */
internal suspend fun <T> executeCancellableOkHttpCall(
    client: OkHttpClient,
    request: Request,
    mapper: (Response) -> T,
): T = suspendCancellableCoroutine { cont ->
    val call = client.newCall(request)
    cont.invokeOnCancellation {
        runCatching { call.cancel() }
    }
    call.enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    response.close()
                    return
                }
                try {
                    val mapped = response.use(mapper)
                    if (cont.isActive) {
                        cont.resume(mapped)
                    }
                } catch (t: Throwable) {
                    if (cont.isActive) {
                        cont.resumeWithException(t)
                    }
                }
            }
        },
    )
}

/** 在响应体字符集基础上读取有界文本；超过上限抛出解析错误，避免异常大响应占满内存。 */
internal fun Response.readBoundedBodyString(
    maxBytes: Int,
    label: String,
): String {
    val body = body
    val declaredLength = body.contentLength()
    if (declaredLength > maxBytes) {
        throw PixivException(
            PixivErrorCode.PARSE_ERROR,
            "$label 响应体积超出安全上限（${maxBytes / 1024} KB）",
            httpStatus = code,
        )
    }
    val input = body.byteStream()
    val out = ByteArrayOutputStream(
        if (declaredLength in 1..maxBytes) declaredLength.toInt() else 8192,
    )
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            throw PixivException(
                PixivErrorCode.PARSE_ERROR,
                "$label 响应体积超出安全上限（${maxBytes / 1024} KB）",
                httpStatus = code,
            )
        }
        out.write(buffer, 0, read)
    }
    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
    return String(out.toByteArray(), charset)
}
