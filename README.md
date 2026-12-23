# Poznámkový blok

Jednoduchý poznámkový blok pro Android (Kotlin, Jetpack Compose): karty, markdown s náhledem, motivy, pluginy.

## Sestavení
Termux: `bash build.sh` (potřebuje JDK 21 a Android SDK).

## Pluginy
Plugin je soubor `.js` s funkcí `run(text)`, která vrací nový text. Dostane vybraný text, nebo celý dokument.

```js
// @name Obrátit řádky
function run(text) {
  return text.split('\n').reverse().join('\n');
}
```

Import: menu ⋮ → Pluginy… → Import .js. Pluginy běží bez přístupu k síti a k souborům.
