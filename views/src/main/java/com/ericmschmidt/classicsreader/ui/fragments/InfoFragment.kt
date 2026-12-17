package com.ericmschmidt.classicsreader.ui.fragments

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ericmschmidt.classicsreader.info.InfoContentBuilder
import com.ericmschmidt.classicsreader.views.R
import com.mukesh.MarkdownView

/**
 * Displays app info (version name, version code, and acknowledgements) for the legacy Views app.
 */
class InfoFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        return inflater.inflate(R.layout.fragment_info, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val markdownView = view.findViewById<MarkdownView>(R.id.info_markdown_view)
        markdownView.setMarkDownText(buildInfoString(requireContext()))
    }

    companion object InfoStringBuilder {
        fun buildInfoString(context: Context): String = InfoContentBuilder.buildInfoString(context)
    }
}
