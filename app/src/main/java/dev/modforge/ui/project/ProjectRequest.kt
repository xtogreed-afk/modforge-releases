package dev.modforge.ui.project

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class CreateKind { REGISTRY, PRESET, MOB, RECIPE, LOOT, TAG, ADVANCEMENT, TEXTURE, MODEL, IMPORT, MIXIN, BUILD, WORKSHOP, META, LANG }

object ProjectRequest {
    var modId by mutableStateOf<String?>(null)
    var file: String? = null
    var create: CreateKind? = null
    var arg: String? = null

    fun send(id: String, file: String? = null, create: CreateKind? = null, arg: String? = null) {
        this.arg = arg
        this.file = file
        this.create = create
        modId = id
    }
}
