package io.github.atollui.island.modules

import android.content.Context
import io.github.atollui.config.IslandConfig

interface IslandFeatureModule {
    val moduleName: String
    fun start(context: Context, config: IslandConfig)
    fun onConfigChanged(config: IslandConfig)
    fun stop()
}
