package com.videodownloader.app

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * NewPipeExtractor [Downloader] implemented over OkHttp, following the same
 * contract as NewPipe's own OkHttp downloader: forwards the extractor's
 * headers, sends a normal Android browser user agent when none is set, and
 * surfaces HTTP 429 as a [ReCaptchaException].
 */
class OkHttpDownloader private constructor() : Downloader() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override fun execute(request: Request): Response {
        val url = request.url()
        val builder = Builder().url(url)

        var hasUserAgent = false
        request.headers().forEach { (name, values) ->
            if (name.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            values.forEach { value -> builder.addHeader(name, value) }
        }
        if (!hasUserAgent) builder.header("User-Agent", USER_AGENT)

        val data = request.dataToSend()
        when (request.httpMethod().uppercase()) {
            "POST" -> {
                val contentType = request.headers()["Content-Type"]?.firstOrNull()
                    ?: request.headers()["content-type"]?.firstOrNull()
                builder.post((data ?: ByteArray(0)).toRequestBody(contentType?.toMediaTypeOrNull()))
            }
            "HEAD" -> builder.head()
            else -> builder.get()
        }

        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("reCaptcha challenge requested by the server", url)
            }
            val body = resp.body?.string() ?: ""
            return Response(
                resp.code,
                resp.message,
                resp.headers.toMultimap(),
                body,
                resp.request.url.toString()
            )
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36"

        val instance: OkHttpDownloader by lazy { OkHttpDownloader() }

        /** Shared client for thumbnails, size probes and lyrics. */
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", USER_AGENT)
                        .build()
                    chain.proceed(req)
                }
                .build()
        }
    }
}
