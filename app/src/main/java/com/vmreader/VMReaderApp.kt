package com.vmreader

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.vmreader.utils.BookCoverFetcher

class VMReaderApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(BookCoverFetcher.Factory())
            }
            .build()
    }
}
