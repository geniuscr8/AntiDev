---
name: web-app-scaffold
description: Build clean, responsive HTML/CSS/JS web apps that run and preview smoothly inside AntiGem's in-app browser.
---

# Web App Scaffold

When building a web app or prototype on the phone:

- Prefer a zero-build structure (`index.html`, `style.css`, `app.js`) unless the user asks for a framework.
- Use semantic HTML5 (`header`, `main`, `nav`, `section`, `button`), a responsive viewport meta tag, and CSS custom properties for theming.
- Handle empty, loading, and error states visibly in the DOM (never rely on `alert()`, `confirm()`, or `prompt()`).
- Log actionable errors to `console.error` so they surface in the browser console.
