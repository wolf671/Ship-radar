# UI guide

A dark control room: the map is the page, and the controls float over it. All other pages use the same colours, cards and tables.
Screenshots: [docs/screenshots](screenshots).

## Tokens

One file holds every colour, size and duration: [`web/src/styles/tokens.scss`](../web/src/styles/tokens.scss). The dark theme is the default. The light theme
sets the same names under `data-theme="light"`. The theme button remembers the choice in this browser.

| Token | Dark | Light | Use |
|---|---|---|---|
| `--bg` | `#0b1220` | `#f4f7fb` | Behind everything, inputs |
| `--surface` | `#111a2b` | `#ffffff` | Panels and cards |
| `--raised` | `#18243a` | `#e9eff7` | Hover, active item, buttons |
| `--border` | `#26344d` | `#cbd6e4` | Lines. Too faint to be the only sign of a control |
| `--text`, `--muted` | `#e6edf7`, `#93a4bd` | `#142033`, `#52617a` | Text, and text of less importance |
| `--accent`, `--on-accent` | `#4c9aff`, `#0b1220` | `#1d63c7`, `#ffffff` | Links, focus, bars, the main button |
| `--risk-high` | `#f0524f` | `#c42b28` | HIGH only |
| `--risk-medium` | `#f5a524` | `#8a5300` | MEDIUM only |
| `--risk-low` | `#3fb27f` | `#1b7a50` | LOW only |
| `--risk-unknown` | `#7c8aa0` | `#566379` | No score yet |
| `--on-risk` | `#0b1220` | `#ffffff` | Text on a risk colour |
| `--signal-*` | five hues | five hues | Kinds of signals, away from the risk colours |
| `--map-*` | | | Water, land and labels, for the online and the offline map |

- **Type:** Inter Variable, served by the app. `--font-small` 12, `--font-body` and `--font-strong` 14, `--font-title` 18, `--font-page` 24, `--font-figure` 28.
  Numbers in columns use tabular figures: `.table` and `.numbers`.
- **Space:** steps of `--space` (8 px), with 4 px inside small parts. `--bar-space` is where a page starts below the bar.
- **Shape:** `--radius-panel` 12 px, `--radius-control` 8 px, one shadow `--shadow`.
- **Motion:** `--motion` 180 ms. With `prefers-reduced-motion` nothing moves.

Who reads the tokens:
- **Optimus UI** through `core/theme/preset.ts`.
- **The map** through `ThemeService.mapColors()`, because WebGL cannot read CSS variables.
- **Charts** as `var(--...)`, because ECharts draws SVG here.

`tokens.spec.ts` checks a text contrast of at least 4.5 to 1 in both themes. A new pair of text and background belongs in that test.

## Components

From [Optimus UI](https://optimus.openng.org) 2.2 (MIT): Dock, MegaMenu, Popover, Dialog, Tabs, Toast, Skeleton. Check that a component exists in its docs, then
add its theme to `preset.ts`: only the themes listed there are in the bundle.

| Need | Use |
|---|---|
| Page | `host: { class: 'page' }`, `h2` for the title, `.lead` for one sentence below it, `h3` for sections, `h4` for cards. The `h1` is in the top bar |
| Card | `class="panel card"` |
| Table | `<div class="table-scroll panel card"><table class="table">`, with `.number` on columns of numbers |
| Pages of a table | `app-pager` |
| Button | `class="button"`, plus `primary` for the one main action. `class="icon-button"` with an `aria-label` |
| Filter | `class="chip"` with `[attr.aria-pressed]`, in a `.chips` row. `toggle()` in `shared/toggle.ts` |
| Label with a field | `class="field"` around a native `<input>` or `<select>` |
| Risk level | `app-risk-badge`: always the word and an icon |
| Data origin | `app-origin-badge`. `core/layout/data-origin-pill` shows the label in the top bar |
| Loading | `app-loading` |
| Nothing to show | `app-empty-state`: say why, and offer a next step |
| Failed | `app-error-state what="The ports" (retry)="..."` |
| Popover in the top bar | `app-bar-popover` |
| Chart | `app-chart-card`: brings loading, empty and error states, and a table with the same numbers |

Tables, selects and inputs are plain HTML with our classes. They work with a keyboard, a screen reader and a phone, and add nothing to the bundle.
Use the Optimus table when a page needs sorting or column filters.

**Add a page:** a route in `app.routes.ts` and an entry in `core/layout/pages.ts`. The menu, the phone menu and the search read that list.

## Keyboard

| Key | Does |
|---|---|
| Ctrl+K (Cmd+K) | Opens the search: ships, ports, pages. Arrow keys and Enter choose |
| Tab, Shift+Tab | Next and previous control, in the order on screen |
| Arrow keys | Move in the menu, the dock and the tabs |
| Esc | Closes the search, a menu or a popover |

## Do

- Show a badge for every record that is not live. On a phone, keep it in the first columns of a table.
- Show loading, empty and error states on every page.
- Keep the focus ring. Every icon button has a label.
- Test both themes at 1440x900 and 390x844, and once with `start.bat --offline`.
- Keep components below about 250 lines, with signals and `OnPush`.

## Don't

- No colours, fonts or shadows inside components. Add a token.
- No risk colours for anything else: errors, health and delays use text, accent or an icon.
- No meaning by colour alone.
- No fonts, icons or scripts from the internet.
- No `primeng` (22 needs a licence key, 21 does not support Angular 22) and no `@angular/material`. `@angular/cdk` stays, because Optimus UI needs it.
- No markup from outside: names from AIS, news titles and answers are always shown as plain text.
