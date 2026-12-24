package io.github.gativrek.momenta.ui.theme

import androidx.annotation.StringRes
import io.github.gativrek.momenta.R

// The names shown for the parts of a theme. Apart from the theme itself, which the PC app shares.

@get:StringRes
val Pattern.labelRes: Int
    get() =
        when (this) {
            Pattern.Halo -> R.string.pattern_halo
            Pattern.Fracture -> R.string.pattern_fracture
            Pattern.Radar -> R.string.pattern_radar
            Pattern.Bars -> R.string.pattern_bars
            Pattern.Speed -> R.string.pattern_speed
            Pattern.Slash -> R.string.pattern_slash
            Pattern.Embers -> R.string.pattern_embers
            Pattern.Rain -> R.string.pattern_rain
            Pattern.Tears -> R.string.pattern_tears
            Pattern.Domain -> R.string.pattern_domain
            Pattern.None -> R.string.pattern_none
        }

@get:StringRes
val Edge.labelRes: Int
    get() =
        when (this) {
            Edge.Sharp -> R.string.edge_sharp
            Edge.Round -> R.string.edge_round
        }

@get:StringRes
val ThemePreset.labelRes: Int
    get() =
        when (this) {
            ThemePreset.Ragnarok -> R.string.preset_ragnarok
            ThemePreset.Justice -> R.string.preset_justice
            ThemePreset.Hangar -> R.string.preset_hangar
            ThemePreset.Bars -> R.string.preset_bars
            ThemePreset.Heaven -> R.string.preset_heaven
            ThemePreset.Azure -> R.string.preset_azure
            ThemePreset.Brimstone -> R.string.preset_brimstone
            ThemePreset.Monsoon -> R.string.preset_monsoon
            ThemePreset.Basement -> R.string.preset_basement
            ThemePreset.Domain -> R.string.preset_domain
        }
