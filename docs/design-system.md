# AntiGem Design System

The AntiGem Android app (`ai.antigem`) uses a **token-driven Material 3** design system built in Jetpack Compose (`app/src/main/java/ai/antigem/theme/`). Every screen, chat bubble, code block, IDE editor, terminal, and drawn wallpaper reads from live snapshot-backed theme state so light/dark switches and custom themes apply immediately without restarting.

---

## 1. Core Architecture

| File | Responsibility |
| --- | --- |
| `theme/Theme.kt` | `GeminiTheme` root composable: resolves `darkTheme` (`isSystemInDarkThemeRobust`), sets edge-to-edge system bars, applies `ThemeTerminal`, provides `LocalIsDarkTheme`, `LocalLanguageVersion`, `LocalLayoutDirection` (RTL), `SafeComposeClipboard`, and `MaterialTheme`. |
| `theme/AppTheme.kt` | `AppTheme` data model, `ThemeTokens` (Material + App/Chat/Code/IDE/Terminal tokens, seed derivation via `ThemeTokens.derive`), and `BuiltInThemes` (`antigem_light` Porcelain, `discord` Dark default, `midnight_aurora`, etc.). |
| `theme/ThemeManager.kt` | Singleton holding `customThemes`, `lightId`, `darkId`, `isDark`, and cached `ThemeColors` (`AppColors`). |
| `theme/Color.kt` | Legacy palette aliases (`ClaudeTerracotta`, `ClaudeDarkSurface`, `QuotaGreen`, etc.) backed by `AppColors`. **New code should use `AppColors` or `MaterialTheme.colorScheme` directly.** |
| `theme/Type.kt` | Base Material 3 `Typography` (`bodyLarge`: `16.sp`, `lineHeight = 24.sp`, `letterSpacing = 0.5.sp`). |
| `theme/ThemeExtras.kt` | Drawn procedural wallpapers (`11` dark worlds, `7` light worlds), `themeHasWallpaper`, `hasThemeWallpaper`, and `typographyFor(themeId)`. |

---

## 2. Color Tokens

AntiGem separates tokens into **Material 3 slots** (read by standard Compose components) and **App tokens** (read via `AppColors` for chat, code, IDE, status, and terminal).

### Default Palettes

| Role | Light Default (`antigem_light` — Porcelain) | Dark Default (`discord`) | `antigem_dark` (Amber Night) | `midnight_aurora` |
| --- | --- | --- | --- | --- |
| `primary` | `#D97706` | `#5865F2` | `#D97706` | `#A78BFA` |
| `secondary` | `#B45309` | `#4752C4` | `#B45309` | `#7C6AE6` |
| `tertiary` | — | `#1ABC9C` | — | `#5EEAD4` |
| `background` | `#F9F9FB` | `#121214` | `#181816` | `#0A0B14` |
| `surface` | `#F9F9FB` | `#1A1A1E` | `#181816` | `#0F111C` |
| `card` | `#FFFFFF` | `#222327` | `#232320` | `#151826` |
| `surface_variant` | `#E8EAED` | `#26272C` | `#32312D` | `#1C2033` |
| `on_background` | `#1C1917` | `#FFFFFF` | `#F5F5F4` | `#E8EAF6` |
| `text_secondary` | `#78716C` | `#B5B6BC` | `#A8A29E` | `#9AA1BF` |
| `border` | `#E5E7EB` | `#2E2F35` | `#34332F` | `#2D313F` |
| `fill` | `#F3F4F6` | `#2A2B30` | `#2C2C2A` | `#212432` |

### Semantic & Chat Tokens (`AppColors`)

- **Chat**: `user_bubble`, `thinking_bg`, `code_bg`, `code_text`
- **Status**: `success` (`#16A34A` / `#23A55A`), `warning` (`#D97706` / `#F0B232`), `danger` (`#DC2626` / `#F23F43`), `info` (`#3B82F6` / `#00A8FC`), plus `*_container` soft fills for badges, banners, and diff summaries.
- **Accents**: `accent_alt`, `accent_indigo`, `accent_teal`, `accent_pink`
- **Syntax Highlighting**: `syntax_keyword`, `syntax_type`, `syntax_string`, `syntax_number`, `syntax_comment`, `syntax_function`, `syntax_annotation`, `syntax_punctuation`, `syntax_control`, `syntax_tag`, `syntax_attribute`
- **IDE & Diffs**: `editor_bg`, `editor_panel`, `editor_text`, `editor_muted`, `editor_border`, `editor_selection`, `editor_line`, `editor_added_bg/text`, `editor_removed_bg/text`, `editor_info_bg/text`
- **Terminal**: `terminal_bg`, `terminal_fg`, `terminal_cursor`, `ansi_0`..`ansi_15`

### Seed-Based Theme Derivation
Custom themes only need to override the `22` seed keys in `ThemeTokens.seeds` (or any subset on top of a `base` theme). `ThemeTokens.derive` computes container colors, contrast-safe `on_*` colors (`ThemeTokens.on(c)`), IDE colors, and ANSI palette colors automatically.

---

## 3. Typography

- **App UI**: `ai.antigem.theme.Typography` (`FontFamily.Default`), scaled dynamically by user **App Text Size** and **Chat Text Scaling** settings.
- **Per-theme font override**: `ThemeExtras.typographyFor(themeId)` can override `fontFamily` across all Material 3 type slots while keeping code in monospace.
- **Code & Terminal**: Always `FontFamily.Monospace` for code blocks, diffs, IDE editor, and terminal emulator.

---

## 4. Shape & Elevation Conventions

Observed across `ai.antigem.ui`:

| Component | Corner Radius | Usage |
| --- | --- | --- |
| Dialogs & Modals | `24.dp` | Full modal sheets, confirmation dialogs |
| Major Panels & Cards | `18.dp` – `20.dp` | Approval panels, account cards, settings groups |
| Standard Cards | `16.dp` | List cards, preview cards |
| Primary Buttons & Action Surfaces | `12.dp` | `Button`, `OutlinedButton`, clickable action `Surface` |
| Icon Containers & Inner Chips | `8.dp` – `10.dp` | `34.dp` icon badges (`alpha = 0.14f` tinted background), inline status chips, code/diff blocks |

- **Borders & Surfaces**: Prefer flat tonal elevation (`AppColors.card`, `surface_container*`) with subtle `1.dp` borders (`AppColors.border` / `outline_variant`) over heavy drop shadows.
- **Edge-to-Edge**: Status bar is `TRANSPARENT`; `GeminiTheme` paints the theme background behind system bars and sets `isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`.

---

## 5. Wallpapers & Readability

`ThemeExtras` provides `18` procedural `DrawScope` wallpapers (`11` dark: `starry_night`, `nebula`, `moonlit_lake`, `ocean_dusk`, `firefly_forest`, `dune_night`, `neon_skyline`, `deep_sea`, `ember_peaks`, `winter_night`, `twilight_peaks`; `7` light: `mountain_mist`, `sunny_sky`, `green_meadow`, `seaside`, `desert_dawn`, `lavender_fields`, `autumn_leaves`) plus user image wallpapers (`ChatWallpaper`).

- When `hasThemeWallpaper()` is `true`, chat top bars, scaffolds, and input areas become translucent/see-through so the wallpaper shows behind them.
- Custom picture wallpapers always enforce `ChatWallpaper.minFade` overlay of the theme's `background` color so text remains legible.

---

## 6. Internationalization & RTL

- Strings come from `ai.antigem.i18n.L` (never hardcode user-facing strings when adding UI).
- `GeminiTheme` provides `LocalLayoutDirection = LayoutDirection.Rtl` automatically when `LanguageManager.isRtl` is `true`—use `Arrangement.spacedBy`, `PaddingValues` with `start`/`end`, and `Alignment.Start`/`End` instead of `left`/`right`.
