package com.telpirion.compose

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.ericmschmidt.classicsreader.MyApplication
import com.telpirion.compose.ui.ReaderApp
import com.telpirion.compose.ui.components.EPUB_FRAGMENT_TAG_PREFIX
import com.telpirion.compose.ui.theme.ReaderTheme
import org.readium.r2.navigator.epub.EpubNavigatorFragment

class MainActivity : AppCompatActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            val stale = supportFragmentManager.fragments.filter {
                it.tag?.startsWith(EPUB_FRAGMENT_TAG_PREFIX) == true
            }
            if (stale.isNotEmpty()) {
                val tx = supportFragmentManager.beginTransaction()
                stale.forEach { tx.remove(it) }
                tx.commitNowAllowingStateLoss()
            }
        }
        enableEdgeToEdge()
        val colorScheme = MyApplication.instance.themeColors
        val customFontFamily = MyApplication.instance.customFontFamily
        setContent {
            ReaderTheme(colorScheme = colorScheme, customFontFamily = customFontFamily) {
                val windowSizeClass = calculateWindowSizeClass(this)
                ReaderApp(windowSizeClass = windowSizeClass)
            }
        }
    }
}
