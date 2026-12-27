package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.models.Scope
import io.ktor.http.ContentType
import io.ktor.server.http.content.staticResources
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import it.krzeminski.snakeyaml.engine.kmp.api.Load
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koin.ktor.ext.inject
import java.util.concurrent.ConcurrentHashMap

const val REQUIRED_SCOPE = "x-required-scope"
private val METHODS = setOf("get", "put", "post", "delete", "options", "head", "patch", "trace")

/**
 * The OpenAPI spec as one viewer sees it: only the operations their credential can call. Route checks are what
 * enforce access; this keeps the docs clear and stops advertising admin endpoints. Served as JSON, which is YAML.
 */
class OpenApiSpec(
    yaml: String,
) {
    @Suppress("UNCHECKED_CAST")
    private val spec = Load(LoadSettings.builder().build()).loadOne(yaml) as Map<String, Any?>
    private val views = ConcurrentHashMap<String, String>()

    fun forViewer(viewer: ApiPrincipal?): String {
        val kind =
            when (viewer) {
                null -> "public"
                is UserPrincipal -> "session"
                is KeyPrincipal -> "key"
            }
        val key = kind + viewer?.scopes.orEmpty().sorted()
        return views.getOrPut(key) { Json.encodeToString(JsonElement.serializer(), filter(viewer).toJson()) }
    }

    private fun filter(viewer: ApiPrincipal?): Map<String, Any?> {
        val paths =
            spec.map("paths").mapNotNull { (path, item) ->
                @Suppress("UNCHECKED_CAST")
                val kept = (item as Map<String, Any?>).filter { (key, op) -> key !in METHODS || canSee(op, viewer) }
                (path to kept).takeIf { kept.keys.any { it in METHODS } }
            }
        val usedTags =
            paths
                .flatMap { (_, item) -> item.filterKeys { it in METHODS }.values }
                .flatMap { op -> ((op as Map<*, *>)["tags"] as? List<*>).orEmpty() }
                .toSet()
        val tags = (spec["tags"] as? List<*>).orEmpty().filter { (it as Map<*, *>)["name"] in usedTags }
        return spec + mapOf("paths" to paths.toMap(), "tags" to tags)
    }

    /** `public` is for everyone, `session` for signed-in people; an operation without a known scope only for Admins. */
    private fun canSee(
        op: Any?,
        viewer: ApiPrincipal?,
    ): Boolean {
        val scopes = viewer?.scopes.orEmpty()
        return when (val required = (op as? Map<*, *>)?.get(REQUIRED_SCOPE)) {
            "public" -> true
            "session" -> viewer is UserPrincipal
            else -> (Scope.fromValue(required as? String ?: "") ?: Scope.ADMIN) in scopes
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.map(key: String) = (this[key] as? Map<String, Any?>).orEmpty()
}

private fun Any?.toJson(): JsonElement =
    when (this) {
        null -> JsonNull
        is Map<*, *> -> JsonObject(entries.associate { (k, v) -> k.toString() to v.toJson() })
        is List<*> -> JsonArray(map { it.toJson() })
        is Boolean -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        else -> JsonPrimitive(toString())
    }

/** `GET /openapi.yaml` filtered for the caller, and the Swagger page that reads it. */
fun Route.openApiRoutes() {
    val authService by inject<IAuthService>()
    val appKeyService by inject<IAppKeyService>()
    val spec by lazy {
        OpenApiSpec(checkNotNull(this::class.java.getResource("/openapi/documentation.yaml")).readText())
    }
    // A stale cookie or key reads the docs as signed out, instead of breaking the page with a 401.
    get("/openapi.yaml") {
        call.respondText(
            spec.forViewer(currentPrincipal(call, authService, appKeyService)),
            ContentType.parse("application/yaml"),
        )
    }
    staticResources("/swagger", "swagger")
}
