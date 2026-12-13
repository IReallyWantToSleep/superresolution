package utils

import groovy.json.JsonOutput
import groovy.json.JsonSlurper

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import utils.ReleasePlan.ArtifactInfo

class CurseForgeUploader {
    static final String DEFAULT_API_BASE_URL = "https://minecraft.curseforge.com"

    // A successful upload only returns a small JSON object with the file ID.
    private static final int RESPONSE_LIMIT = 16 * 1024

    static String determineReleaseType(String modVersion, List<String> labels) {
        Set<String> preReleaseLabels = [
                "alpha",
                "beta",
                "pre",
                "rc",
                "dev",
                "snapshot",
                "nightly"
        ] as Set<String>
        boolean isDevelopmentBuild = labels.any { String label ->
            preReleaseLabels.contains(label.toLowerCase(Locale.ROOT))
        }
        return modVersion.contains("-") || isDevelopmentBuild ? "beta" : "release"
    }

    static Map<String, Object> createMetadata(ReleasePlan plan, ArtifactInfo artifact) {
        List<String> gameVersionNames = new ArrayList<>(artifact.gameVersions)
        gameVersionNames.add(artifact.loaderName)
        gameVersionNames.add("Client")

        Map<String, Object> metadata = new LinkedHashMap<>()
        metadata["changelog"] = plan.changelog
        metadata["changelogType"] = "markdown"
        metadata["gameVersionNames"] = gameVersionNames
        metadata["releaseType"] = determineReleaseType(artifact.modVersion, artifact.labels)
        if (plan.mod == ReleaseMod.WISTERIA) {
            metadata["relations"] = [projects: [[
                    slug: "super-resolution", projectID: ReleaseMod.SR.curseForgeId.toInteger(), type: "requiredDependency"
            ]]]
        }
        return metadata
    }

    static long uploadFile(
            ReleasePlan plan,
            ArtifactInfo artifact,
            String apiToken,
            String apiBaseUrl = DEFAULT_API_BASE_URL
    ) {
        if (apiToken == null || apiToken.isBlank()) {
            throw new IllegalArgumentException("缺少环境变量 CURSEFORGE_API_TOKEN")
        }

        String boundary = "----SuperResolutionCurseForge${UUID.randomUUID()}"
        String metadataJson = JsonOutput.toJson(createMetadata(plan, artifact))
        String safeFileName = artifact.file.name
                .replace("\r", "")
                .replace("\n", "")
                .replace("\"", "%22")

        byte[] metadataPart = (
                "--${boundary}\r\n"
                        + "Content-Disposition: form-data; name=\"metadata\"\r\n"
                        + "Content-Type: application/json; charset=UTF-8\r\n"
                        + "\r\n"
                        + metadataJson
                        + "\r\n"
                        + "--${boundary}\r\n"
                        + "Content-Disposition: form-data; name=\"file\"; "
                        + "filename=\"${safeFileName}\"\r\n"
                        + "Content-Type: application/java-archive\r\n"
                        + "\r\n"
        ).getBytes(StandardCharsets.UTF_8)
        byte[] closingPart = "\r\n--${boundary}--\r\n".getBytes(StandardCharsets.UTF_8)

        HttpRequest.BodyPublisher body = HttpRequest.BodyPublishers.concat(
                HttpRequest.BodyPublishers.ofByteArray(metadataPart),
                HttpRequest.BodyPublishers.ofFile(artifact.file.toPath()),
                HttpRequest.BodyPublishers.ofByteArray(closingPart)
        )

        String normalizedBaseUrl = apiBaseUrl.replaceAll("/+\$", "")
        URI uploadUri = URI.create(
                "${normalizedBaseUrl}/api/projects/${plan.mod.curseForgeId}/upload-file"
        )
        HttpRequest request = HttpRequest.newBuilder(uploadUri)
                .timeout(Duration.ofMinutes(30))
                .header("User-Agent", "SuperResolution-Gradle-Uploader/1.0 (https://github.com/IReallyWantToSleep/superresolution)")
                .header("Accept", "application/json")
                .header("Content-Type", "multipart/form-data; boundary=${boundary}")
                .header("X-Api-Token", apiToken)
                .POST(body)
                .build()

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build()
        HttpResponse<InputStream> response
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt()
            throw new IOException("上传 ${artifact.file.name} 时被中断", interrupted)
        }

        // HTML challenges can echo megabytes of multipart data. Never copy a response
        // body or parser exception into Gradle's output events, even for HTTP 200.
        try (InputStream stream = response.body()) {
            int status = response.statusCode()
            String context = "CurseForge ${plan.mod.curseForgeId} / ${artifact.file.name}: HTTP ${status}"
            String ray = response.headers().firstValue("cf-ray").orElse("")
            if (ray ==~ /[0-9a-fA-F]{8,32}(-[A-Z]{3})?/) context += " (Ray ID: ${ray})"
            if (response.headers().firstValue("cf-mitigated").orElse("").equalsIgnoreCase("challenge")) {
                throw challengeError(context)
            }
            byte[] data = stream.readNBytes(RESPONSE_LIMIT + 1)
            String text = new String(data, StandardCharsets.UTF_8).trim()
            if (text.startsWith("<") && (text.contains("/cdn-cgi/challenge-platform/") || text.contains("_cf_chl_opt"))) {
                throw challengeError(context)
            }
            if (text.startsWith("<") || response.headers().firstValue("Content-Type").orElse("")
                    .toLowerCase(Locale.ROOT).startsWith("text/html")) {
                throw new IOException("${context}，收到 HTML 页面而非上传 API 响应，请检查 CurseForge 项目文件列表。")
            }
            if (data.length > RESPONSE_LIMIT) {
                throw new IOException("${context}，响应超过 ${RESPONSE_LIMIT} 字节，已停止读取。请检查项目文件列表。")
            }
            Object json = null
            try {
                json = new JsonSlurper().parseText(text)
            } catch (groovy.json.JsonException | IllegalArgumentException ignored) {
                // JsonSlurper errors may contain the raw response. Report status only.
            }
            if (status < 200 || status >= 300) {
                String detail = errorDetail(json, text, apiToken)
                String hint = status in [401, 403] ? " 请检查上传 Token 和项目文件上传权限。" : ""
                throw new IOException("${context} ${detail}${hint}".trim())
            }
            if (!(json instanceof Map) || !(json.id instanceof Number)) {
                throw new IOException("${context}，未收到有效文件 ID，请先检查项目文件列表再重试。")
            }
            return ((Number) json.id).longValue()
        }
    }

    private static String errorDetail(Object json, String text, String apiToken) {
        String detail
        if (json instanceof Map) {
            def code = json.errorCode ?: json.code
            def message = [json.errorMessage, json.message, json.detail, json.error, json.title]
                    .find { it instanceof String && !it.isBlank() }
            detail = code instanceof Number || code instanceof String ? "errorCode=${code} " : ""
            if (message) detail += message
            if (json.errors instanceof Map || json.errors instanceof List) {
                detail += " " + JsonOutput.toJson(json.errors)
            }
        } else if (json instanceof String) {
            detail = json
        } else if (json == null && !text.startsWith('{') && !text.startsWith('[')) {
            detail = text
        }
        if (!detail?.trim()) {
            return text.isEmpty() ? "响应正文为空。" : "响应中没有可识别的错误信息。"
        }
        return detail.replace(apiToken, "[redacted]").replaceAll(/[\p{Cntrl}]+/, " ").trim().take(512)
    }

    private static IOException challengeError(String context) {
        return new IOException("${context}，Cloudflare 返回了验证页，无法确认 API 是否接受了上传。" +
                "请检查项目文件列表，如仍被拦截，请将 Ray ID 提交给 CurseForge 支持。")
    }
}
