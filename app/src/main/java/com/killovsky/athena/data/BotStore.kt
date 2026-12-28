package com.killovsky.athena.data

import android.content.Context
import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.bot.BotConfig

class BotStore(context: Context) {
    private val preferences = context.getSharedPreferences("athena", Context.MODE_PRIVATE)

    var config: BotConfig
        get() = preferences.getString(CONFIG, null)?.let { BotConfig.fromMap(Json.parseObject(it)) } ?: BotConfig()
        set(value) = preferences.edit().putString(CONFIG, Json.write(value.toMap())).apply()

    var commands: List<DynamicCommand>
        get() = preferences.getString(COMMANDS, null)?.let(DynamicCommand::parseList) ?: emptyList()
        set(value) = preferences.edit().putString(COMMANDS, DynamicCommand.writeList(value)).apply()

    private companion object {
        const val CONFIG = "config"
        const val COMMANDS = "commands"
    }
}
