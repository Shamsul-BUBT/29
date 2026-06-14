package com.twentynine.core

import kotlinx.serialization.json.Json

object Protocol {
    val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "type"
        encodeDefaults = true
    }
}
