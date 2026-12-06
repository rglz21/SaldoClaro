package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Layered Monochrome Dark Mode Palette (Pure Black -> Obsidian -> Charcoal -> Graphite -> Slate -> Silver -> White)
val PureBlack = Color(0xFF000000)
val ObsidianSurface = Color(0xFF101014)
val CharcoalCardSurface = Color(0xFF17171D)
val GraphiteElevatedSurface = Color(0xFF22222A)
val SlateRaisedSurface = Color(0xFF2E2E38)

// Crisp Monochrome Borders (designed to make every button & selectable surface unmistakably distinct)
val SubtleCardBorder = Color(0xFF343440)
val InteractiveSurfaceBorder = Color(0xFF525260)
val StrongButtonBorder = Color(0xFF6C6C7C)
val SelectedHighlightBorder = Color(0xFFAEAEBC)

// Monochrome Foregrounds
val CrispWhite = Color(0xFFFFFFFF)
val SoftWhite = Color(0xFFE6E6EC)
val MutedSilver = Color(0xFFA8A8B6)

// Strict Semantic Financial Amount Colors (Green = Positive, Blue = Neutral/Transfer, Red = Negative)
val AmountPositiveGreen = Color(0xFF22C55E)
val AmountNeutralBlue = Color(0xFF60A5FA)
val AmountNegativeRed = Color(0xFFFF5252)

// Monochrome dark container chips (keeps UI strictly Black/Gray/White while amounts shine in semantic colors)
val DarkAmountPillSurface = Color(0xFF202028)
val DarkDestructiveContainer = Color(0xFF261A1C)
val LightDestructiveText = Color(0xFFFFB4B6)

// Monochrome Editorial Chart Palette (keeps category slices distinguishable without breaking Black/Gray/White look)
val ChartPalette = listOf(
    Color(0xFFFFFFFF), // Pure White
    Color(0xFFD4D4D8), // Zinc 300
    Color(0xFFA1A1AA), // Zinc 400
    Color(0xFF71717A), // Zinc 500
    Color(0xFF52525B), // Zinc 600
    Color(0xFFE4E4E7), // Zinc 200
    Color(0xFFB4B4BC), // Silver
    Color(0xFF8C8C96), // Pewter
    Color(0xFF63636E), // Graphite
    Color(0xFF3F3F46), // Charcoal
)
