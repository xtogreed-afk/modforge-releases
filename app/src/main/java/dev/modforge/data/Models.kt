package dev.modforge.data

import kotlinx.serialization.Serializable

@Serializable
data class VersionMatrix(
    val schema: Int,
    val snapshot: String,
    val loaders: List<LoaderDef>,

    val source: String = "snapshot",
    val updatedAt: Long = 0L,
)

@Serializable
data class LoaderDef(
    val id: String,
    val name: String,
    val tagline: String,

    val metadataFile: String,
    val entries: List<Entry>,
)

@Serializable
data class Entry(
    val mc: String,
    val java: Int,

    val note: String? = null,

    val isNew: Boolean = false,

    val vars: Map<String, String>,
    val mappings: List<MappingOption> = emptyList(),
)

@Serializable
data class MappingOption(
    val id: String,
    val name: String,

    val snippet: String = "",
)

@Serializable
data class TemplateFile(

    val from: String,

    val to: String,
)

@Serializable
data class TemplateManifest(
    val common: List<TemplateFile>,
    val loaders: Map<String, List<TemplateFile>>,
)

@Serializable
data class ProjectMeta(
    val config: dev.modforge.generator.ProjectConfig,
    val loaderName: String,
    val createdAt: Long,
    val fileCount: Int,

    val source: String = "builtin",

    val notes: List<String> = emptyList(),
)
