package dev.modforge.build

import dev.modforge.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLEncoder

object LatestJar {
    class Result(val jar: File, val sha: String, val fromCache: Boolean, val runUrl: String?)

    private fun isMain(f: File) =
        f.isFile && f.name.endsWith(".jar") && !f.name.endsWith("-sources.jar") && !f.name.endsWith("-dev.jar")

    fun local(outDir: File): File? =
        outDir.listFiles().orEmpty().filter(::isMain).maxByOrNull { it.lastModified() }

    suspend fun fetch(cfg: RemoteConfig, modId: String, outDir: File): Result = withContext(Dispatchers.IO) {
        val api = GitHubApi(cfg.token)
        val repoPath = "/repos/${cfg.owner}/${cfg.repo}"
        val branch = URLEncoder.encode(cfg.branch, "UTF-8")
        val r = api.request("GET", "$repoPath/actions/runs?branch=$branch&status=success&per_page=1")
        when {
            r.code == 401 -> throw AuthExpiredException()
            r.code == 404 -> throw BuildException(tr("Репозиторий не найден или токен не видит его", "Repository not found or the token has no access to it") + GitHubConfig.accessHint())
            !r.ok -> throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
        }
        val run = r.json()["workflow_runs"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw BuildException(tr("В ветке ${cfg.branch} ещё нет успешных сборок", "No successful builds in branch ${cfg.branch} yet"))
        val sha = run["head_sha"]?.jsonPrimitive?.contentOrNull ?: throw BuildException(tr("GitHub не назвал коммит сборки", "GitHub didn't return the build commit"))
        val runId = run["id"]?.jsonPrimitive?.contentOrNull ?: throw BuildException(tr("GitHub не назвал номер сборки", "GitHub didn't return the build number"))
        val url = run["html_url"]?.jsonPrimitive?.contentOrNull

        val prefix = "${sha.take(7)}-"
        val cached = outDir.listFiles().orEmpty().filter { isMain(it) && it.name.startsWith(prefix) }.maxByOrNull { it.lastModified() }
        if (cached != null) return@withContext Result(cached, sha, true, url)

        val jars = RemoteBuilder.downloadJars(api, repoPath, runId, sha, modId, outDir) { _, _ -> }
        val main = jars.firstOrNull(::isMain) ?: jars.first()
        Result(main, sha, false, url)
    }
}
