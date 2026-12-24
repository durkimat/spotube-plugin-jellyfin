package dev.spotube.jellyfin

import org.spotube.plugin_interfaces.host_apis.HttpClientAPI
import org.spotube.plugin_interfaces.host_apis.HttpMethod
import org.spotube.plugin_interfaces.host_apis.HttpResponse
import org.spotube.plugin_interfaces.host_apis.PersistedStorageAPI
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers

/** Stands in for the app's networking. */
class Http : HttpClientAPI {
    private val client = HttpClient.newHttpClient()

    override suspend fun request(
        method: HttpMethod, url: String, requestHeaders: Map<String, String>?, body: String?,
    ): HttpResponse {
        val request = HttpRequest.newBuilder(URI(url))
        requestHeaders?.forEach { (name, value) -> request.header(name, value) }
        request.method(
            method.value,
            body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody(),
        )
        val response = client.send(request.build(), BodyHandlers.ofString())
        return HttpResponse(response.statusCode(), emptyMap(), response.body())
    }
}

class Storage : PersistedStorageAPI {
    private val values = mutableMapOf<String, String>()
    override suspend fun putString(key: String, value: String) { values[key] = value }
    override suspend fun getString(key: String) = values[key]
    override suspend fun remove(key: String) { values.remove(key) }
    override suspend fun getKeys() = values.keys.toList()
}
