# Stat Claude — UX iteration 2 (short design)

Дата: 2026-12-08 · Базується на: `2026-12-07-claude-usage-widget-design.md` · Статус: на затвердження

## Навіщо
Після першої перевірки в sandbox автор хоче, щоб індикатори читалися з одного погляду, а назва, тексти й іконка були простими для користувача Marketplace.

## Рішення (затверджені в розмові)
1. **Три окремі віджети** `ctx`, `5h`, `7d` — кожен із баром і відсотком; кожен вимикається окремо через стандартне меню статус-бару (окрема `StatusBarWidgetFactory` на кожен). Порядок: ctx, 5h, 7d.
2. **Колір бару — плавний (варіант A):** весь бар одного кольору, що інтерполюється за відсотком між опорними точками: зелений → жовтий → помаранчевий → червоний. Зелений до точки, з якої починається перехід у жовтий (перехід триває 20 п.п. перед «Yellow from»).
   - Context: Yellow from 70, Orange from 85, Red from 95.
   - Limits (5h і 7d спільні): Yellow from 75, Orange from 90, Red from 97.
   - Колір відсотка — той самий, що й бару, коли ≥ Yellow from; інакше звичайний текст.
3. **ctx не ховається** на вкладці файлу (попереднє правило вибору сесії лишається). У тултіпі завжди видно, яка сесія показана.
4. **Назва: «Stat Claude».** Plugin ID без змін (`io.github.valeriisynenko.claudestat`). Settings → Tools → **Stat Claude** (проблема з `&` зникає).
5. **Тултіпи — стиль B (таблиця з вирівняними колонками), англійською (+ українська локалізація):**
   - Context: заголовок `Context Window Usage · <session name>`; рядки Full (кольорова крапка + %), Tokens `880k / 1M`, Model, Updated; блок Other sessions (⚠ біля тих, що ≥ Yellow from).
   - 5h / 7d: заголовок `5-hour limit` / `7-day limit`; рядки Used (крапка + %), Resets `in 1 h 12 min`, Updated.
6. **Сторінка налаштувань:** групи «Context window usage» і «Usage limits (5-hour and 7-day)», у кожній три поля Yellow/Orange/Red from з кольоровими крапками, рядок-пояснення і смужка-превʼю градієнта; секція «Claude Code connection» з крапкою статусу, фразою «Connected — Claude Code sends usage data to this plugin.», кнопкою Disconnect (і Keep my statusLine для REPLACED_EXTERNALLY) та підказкою «To hide a single indicator, right-click the status bar.»
   - Валідація: 1..100, Yellow < Orange < Red.
7. **Опис плагіна:** текст із макета (What you get / Setup / What happens when you connect / Privacy / «Not affiliated with Anthropic. Usage limits require a Claude Pro or Max plan.»). Виправити подвійне екранування `&` («amp;») при генерації з README.
8. **Іконка:** `pluginIcon.svg` + `pluginIcon_dark.svg` 40×40 — кільце прогресу з градієнтом зелений→жовтий→помаранчевий→червоний, у центрі `>_`. Без логотипа Claude/Anthropic (торгова марка).

## Підходи
Розглянуто: один віджет лімітів із двома барами — відкинуто (не можна вимкнути 5h і 7d окремо); набір фіксованих відтінків — відкинуто (сходинки замість плавного переходу). Обрано: три фабрики віджетів + обчислення кольору інтерполяцією `JBColor` (світла/темна тема).

## Обмеження
- Плагін ще не опубліковано → міграція збережених порогів не потрібна (модель змінюється напряму).
- UI-тексти лише з bundle (en + uk, однакові ключі).
- Нічого не пушити (рішення автора).

## Лишено розробнику
- Точні RGB опорних кольорів для світлої/темної теми (вихідні: #59a869, #e0b84f, #e67e22, #f75464).
- Як саме отримати назву віджета в меню статус-бару (`getDisplayName`) — «Stat Claude: Context», «…: 5-hour limit», «…: 7-day limit».
