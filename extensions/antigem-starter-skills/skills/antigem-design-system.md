---
name: antigem-design-system
description: Enforce AntiGem's Compose token system, shapes, wallpaper translucency, and RTL rules when editing Android UI.
---

# AntiGem Design System

Apply these rules whenever creating or modifying Compose UI in `app/src/main/java/ai/antigem/ui/`:

- Use `MaterialTheme.colorScheme.*` and `AppColors.*` (`primary`, `background`, `card`, `textSecondary`, `border`, `fill`, `success`, `warning`, `danger`, `info`, `*_container`) — never hardcode hex colors or use legacy `Color.kt` aliases.
- Check `isAppInDarkTheme()` instead of `isSystemInDarkTheme()`.
- Check `hasThemeWallpaper()` on chat/sidebar containers so active wallpapers remain visible.
- Follow corner radius conventions: `24.dp` dialogs, `16–20.dp` cards/panels, `12.dp` buttons, `8–10.dp` chips and icon badges.
- Use `FontFamily.Monospace` for code, file paths, commands, and logs.
- Put user-facing strings in `ai.antigem.i18n.L` and use `start`/`end` padding for RTL support.
