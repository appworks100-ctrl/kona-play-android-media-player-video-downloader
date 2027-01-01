# "More apps" tab of the About page

The tab shows only when `app/src/main/assets/more_apps/apps.json` holds at least one complete entry (name and https link).

```json
[
  {
    "name": "App name",
    "name_ar": "اسم التطبيق",
    "line": "One quiet line about it.",
    "line_ar": "سطر هادئ يصفه.",
    "url": "https://example.com/app",
    "icon": "app.webp"
  }
]
```

`name_ar`, `line`, `line_ar` and `icon` are optional. Icons (square, about 192 px, webp or png) go into the same folder.
