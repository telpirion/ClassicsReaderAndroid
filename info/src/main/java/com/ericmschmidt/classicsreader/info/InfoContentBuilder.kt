package com.ericmschmidt.classicsreader.info

import android.content.Context
import android.os.Build
import java.io.BufferedReader
import com.ericmschmidt.classicsreader.R as CoreR

/** Builds the Markdown about/info document by filling app metadata placeholders. */
object InfoContentBuilder {
    fun buildInfoString(context: Context): String {
        val template = context.resources
            .openRawResource(R.raw.info)
            .bufferedReader()
            .use(BufferedReader::readText)

        val appName = context.getString(CoreR.string.app_name)
        val appDescription = context.getString(CoreR.string.app_description)
        val versionInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = versionInfo.versionName.orEmpty()
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            versionInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            versionInfo.versionCode.toLong()
        }

        return template
            .replace("{{appName}}", appName)
            .replace("{{appDescription}}", appDescription)
            .replace("{{versionName}}", versionName)
            .replace("{{versionCode}}", versionCode.toString())
    }
}
