package com.jamvello

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
