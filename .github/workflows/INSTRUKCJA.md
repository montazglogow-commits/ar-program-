# Do wgrania ręcznie przez Adriana (Muse nie ma uprawnienia workflows — GitHub zwraca 403)

## 1. Trzy pliki workflow

W repozytorium `montazglogow-commits/ar-program-` na GitHubie:
otwórz folder `.github/workflows/`, a dla każdego pliku poniżej:
**Add file → Create new file** (albo otwórz istniejący `build-apk.yml` i edytuj),
wklej całą zawartość i zatwierdź (Commit changes).

- `build-apk.yml` — zastępuje obecny: testy + build + podpis stałym kluczem z sekretów,
  artefakt nazywa się teraz `KaszmirAR-debug` (koniec z mylącą nazwą v2.0).
- `ci.yml` — nowy: testy jednostkowe logiki przy każdym pushu/PR.
- `release.yml` — nowy: przy tagu `v*` buduje podpisany APK i publikuje GitHub Release.

## 2. Sekrety podpisywania

Repo → **Settings → Secrets and variables → Actions → New repository secret**.
Dodaj cztery sekrety (wartości w plikach w folderze `signing/` u Muse —
przekaże je w czacie/na Dysku, NIE ma ich w repo):

- `KASZMIR_KEYSTORE_BASE64` — cała zawartość `kaszmir-ar-release.jks.base64.txt`
- `KASZMIR_KEYSTORE_PASSWORD`
- `KASZMIR_KEY_ALIAS` — `kaszmir-ar`
- `KASZMIR_KEY_PASSWORD` — takie samo jak hasło keystore'a

Szczegóły i powód: `docs/PODPISYWANIE-I-WYDANIA.md` w repo (już wypchnięte).

## 3. Po dodaniu sekretów i workflow

Actions → „Build Kaszmir AR APK” → Run workflow. Artefakt `KaszmirAR-debug`
będzie podpisany stałym kluczem. Pierwsza instalacja na telefon z wersją
podpisaną kluczem debug wymaga jednorazowego odinstalowania starej aplikacji —
najpierw wyeksportuj foldery w aplikacji 2.6 (Foldery → Eksportuj kopię…),
a po instalacji zaimportuj kopię z powrotem.

Wydanie: Releases → Draft a new release → tag `v2.6` → Publish.
Workflow dołączy podpisany `KaszmirAR-v2.6.apk`.
