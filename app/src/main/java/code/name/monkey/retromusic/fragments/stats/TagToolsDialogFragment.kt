/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import code.name.monkey.retromusic.R

object TagToolsDialogFragment {
    fun show(fragment: Fragment) {
        fragment.findNavController().navigate(R.id.tag_tools_fragment)
    }
}
