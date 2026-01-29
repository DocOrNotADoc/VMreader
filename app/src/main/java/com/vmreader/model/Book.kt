package com.vmreader.model

import java.io.File

data class Book(
    val title: String,
    val path: String,
    val format: String,
    val size: Long,
    val lastModified: Long
)
