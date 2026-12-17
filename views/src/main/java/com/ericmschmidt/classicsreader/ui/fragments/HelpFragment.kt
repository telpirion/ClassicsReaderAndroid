package com.ericmschmidt.classicsreader.ui.fragments

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ericmschmidt.classicsreader.info.HelpContentLoader
import com.ericmschmidt.classicsreader.views.R
import com.mukesh.MarkdownView

/**
 * Displays the help file for the legacy Views app.
 */
class HelpFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        return inflater.inflate(R.layout.fragment_help, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val markdownView = view.findViewById<MarkdownView>(R.id.help_markdown_view)
        markdownView.setMarkDownText(buildHelpString(view.context))
    }

    companion object HelpFragmentBuilder {
        fun buildHelpString(context: Context): String = HelpContentLoader.buildHelpString(context)
    }
}
