package com.ericmschmidt.classicsreader

import android.app.Application
import android.content.Context
import androidx.compose.material3.ColorScheme
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.utilities.ITextConverter

/**
 * Base Application holding the lazily constructed language library, theme scheme,
 * and optional text converter supplied by each language flavor.
 */
open class MyApplication(
    libraryFactory: () -> Library,
    val themeColors: ColorScheme,
    converterFactory: (() -> ITextConverter)? = null,
) : Application() {

    data class ApplicationInstance(
        val context: Context,
        val library: Library,
        val isNonRomanChar: Boolean,
        val textConverter: ITextConverter?,
    )

    val library: Library by lazy(libraryFactory)
    val isNonRomanChar: Boolean = converterFactory != null
    val converter: ITextConverter? by lazy { converterFactory?.invoke() }

    init {
        instance = this
    }

    companion object Factory {
        lateinit var instance: MyApplication
            private set

        fun applicationInstance(): ApplicationInstance = ApplicationInstance(
            context = instance,
            library = instance.library,
            isNonRomanChar = instance.isNonRomanChar,
            textConverter = instance.converter,
        )
    }
}
