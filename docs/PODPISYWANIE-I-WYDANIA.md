# Kaszmir AR — podpisywanie APK, testy CI i wydania

## Dlaczego stały klucz

Do wersji 2.5 każdy build w GitHub Actions był podpisywany losowym kluczem
debug. Android pozwala aktualizować aplikację tylko APK podpisanym **tym samym**
kluczem, więc każda nowa wersja wymagała odinstalowania poprzedniej (z utratą
folderów pomiarów). Od 2.6 build czyta stały klucz z GitHub Secrets i podpisuje
nim zarówno debug, jak i release. Po pierwszym zainstalowaniu wersji podpisanej
stałym kluczem kolejne aktualizują się normalnie, bez utraty danych.

> Uwaga: przejście z wersji podpisanej kluczem debug na stały klucz wymaga
> jednorazowego odinstalowania starej aplikacji. Foldery pomiarów warto wcześniej
> wyeksportować: Foldery → „Eksportuj kopię zapasową folderów…”, a po instalacji
> nowej wersji wczytać: Foldery → „Importuj kopię zapasową folderów…”.

## Sekrety do dodania (jednorazowo, robi właściciel repo)

GitHub → repozytorium `ar-program-` → **Settings → Secrets and variables →
Actions → New repository secret**. Dodaj cztery sekrety:

| Nazwa sekretu | Wartość |
|---|---|
| `KASZMIR_KEYSTORE_BASE64` | zawartość pliku `kaszmir-ar-release.jks.base64.txt` (jedna linia) |
| `KASZMIR_KEYSTORE_PASSWORD` | hasło keystore'a |
| `KASZMIR_KEY_ALIAS` | `kaszmir-ar` |
| `KASZMIR_KEY_PASSWORD` | hasło klucza (przy PKCS12 takie samo jak hasło keystore'a) |

Plik keystore'a (`.jks`) i hasła **nigdy** nie trafiają do repozytorium
(`.gitignore` blokuje `*.jks`/`*.keystore`). Trzymaj kopię pliku `.jks` i haseł
poza telefonem i poza GitHubem (np. menedżer haseł + dysk). **Utrata klucza =
brak możliwości aktualizowania aplikacji u klientów** — trzeba by wydawać ją
jako nową.

## Workflow

- `.github/workflows/build-apk.yml` — testy + `assembleDebug`, artefakt
  `KaszmirAR-debug`. Bez sekretów działa dalej (klucz debug + ostrzeżenie).
- `.github/workflows/ci.yml` — testy jednostkowe logiki
  (`testDebugUnitTest`: pomiar, import KM1/JSON, kopia zapasowa) + build
  kontrolny przy każdym pushu/PR dotyczącym `android-ar/**`.
- `.github/workflows/release.yml` — przy tagu `v*` buduje podpisany
  `assembleRelease`, nazywa plik `KaszmirAR-vX.Y.apk` i publikuje go w
  GitHub Releases. Bez sekretu podpisywania przerywa z błędem, żeby nie
  opublikować nieaktualizowalnego APK.

## Wydanie nowej wersji

1. Podbij `versionCode` i `versionName` w `android-ar/app/build.gradle.kts`.
2. Wypchnij zmiany na `main` (CI + build APK przejdą automatycznie).
3. Utwórz tag zgodny z wersją, np. `v2.6` (GitHub → Releases → Draft a new
   release → Choose a tag → wpisz `v2.6` → Publish, albo
   `git tag v2.6 && git push origin v2.6`).
4. Workflow „Release Kaszmir AR” dołączy podpisany APK do wydania.
