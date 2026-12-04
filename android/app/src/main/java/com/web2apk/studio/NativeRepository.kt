package com.web2apk.studio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject

data class SiteFile(val name: String, val uri: String)
data class WebProject(val id: String, val name: String, val url: String, val offline: Boolean, val files: List<SiteFile>, val created: Long)
data class AppBuild(val id: String, val projectId: String, val name: String, val packageName: String, val version: String, val versionCode: Int, val homepage: String, val orientation: String, val format: String, val fullscreen: Boolean, val hideTitle: Boolean, val allowZoom: Boolean, val javascript: Boolean, val externalLinks: Boolean, val created: Long, val projectUrl: String, val files: List<SiteFile>)

object NativeRepository {
    private const val PREFS = "web2apk_native"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun loadProjects(context: Context): List<WebProject> = runCatching {
        val a = JSONArray(prefs(context).getString("projects", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> WebProject(o.getString("id"), o.getString("name"), o.optString("url"), o.optBoolean("offline"), parseFiles(o.optJSONArray("files")), o.optLong("created")) } }
    }.getOrDefault(emptyList())
    fun saveProjects(context: Context, items: List<WebProject>) {
        val a = JSONArray(); items.forEach { p -> a.put(JSONObject().put("id", p.id).put("name", p.name).put("url", p.url).put("offline", p.offline).put("created", p.created).put("files", filesJson(p.files))) }; prefs(context).edit().putString("projects", a.toString()).apply()
    }
    fun loadBuilds(context: Context): List<AppBuild> = runCatching {
        val a = JSONArray(prefs(context).getString("builds", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> AppBuild(o.getString("id"), o.getString("projectId"), o.getString("name"), o.getString("packageName"), o.getString("version"), o.getInt("versionCode"), o.getString("homepage"), o.getString("orientation"), o.getString("format"), o.getBoolean("fullscreen"), o.getBoolean("hideTitle"), o.getBoolean("allowZoom"), o.getBoolean("javascript"), o.getBoolean("externalLinks"), o.getLong("created"), o.optString("projectUrl"), parseFiles(o.optJSONArray("files"))) } }
    }.getOrDefault(emptyList())
    fun saveBuilds(context: Context, items: List<AppBuild>) {
        val a = JSONArray(); items.forEach { b -> a.put(JSONObject().put("id", b.id).put("projectId", b.projectId).put("name", b.name).put("packageName", b.packageName).put("version", b.version).put("versionCode", b.versionCode).put("homepage", b.homepage).put("orientation", b.orientation).put("format", b.format).put("fullscreen", b.fullscreen).put("hideTitle", b.hideTitle).put("allowZoom", b.allowZoom).put("javascript", b.javascript).put("externalLinks", b.externalLinks).put("created", b.created).put("projectUrl", b.projectUrl).put("files", filesJson(b.files))) }; prefs(context).edit().putString("builds", a.toString()).apply()
    }
    fun displayName(context: Context, uri: Uri): String = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else uri.lastPathSegment ?: "site-file" } }.getOrNull() ?: uri.lastPathSegment ?: "site-file"
    private fun filesJson(files: List<SiteFile>) = JSONArray().also { a -> files.forEach { a.put(JSONObject().put("name", it.name).put("uri", it.uri)) } }
    private fun parseFiles(a: JSONArray?): List<SiteFile> = if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it).let { o -> SiteFile(o.getString("name"), o.getString("uri")) } }
}
