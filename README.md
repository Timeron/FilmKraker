# <img src="docs/img/icon.png" width="40" align="top" alt=""> FilmKraker

Przycinanie filmów MP4 w Windows (JavaFX + wbudowany FFmpeg): ucinanie początku i końca suwakami,
wycinanie fragmentów ze środka, podgląd stopklatek i zapis do `CUT_<nazwa>.mp4`.

![FilmKraker](docs/img/02-edycja.png)

📖 **Pełna instrukcja: [docs/INSTRUKCJA.md](docs/INSTRUKCJA.md)**. Opisuje obsługę, uruchamianie,
tworzenie paczki ZIP i rozwiązywanie problemów.

📝 **Historia zmian: [RELEASE_NOTES.md](RELEASE_NOTES.md)**.

## Szybki start

| Cel | Polecenie / działanie |
|---|---|
| Uruchomienie gotowej aplikacji | rozpakuj `FilmKraker-<wersja>-windows-x64.zip` i uruchom `FilmKraker\FilmKraker.exe` |
| Zbudowanie paczki ZIP | `deploy.bat` → `release\FilmKraker-<wersja>-windows-x64.zip` (+ kopia w `C:\__Programowanie\__Projekty\__Releases`) |
| Zbudowanie samego `.exe` | `mvnw clean package -Pexe` → `target\dist\FilmKraker\FilmKraker.exe` |
| Uruchomienie z kodu | `mvnw javafx:run` albo klasa `com.timeron.filmkraker.Launcher` w IDE |
| Testy | `mvnw test` |
| Włączenie automatycznego podbijania wersji (raz po `git clone`) | `git config core.hooksPath .githooks` |
| Opis zmian do najbliższej wersji | sekcja `## [Niewydane]` w `RELEASE_NOTES.md` (hook nada jej numer przy commicie) |

Do budowania potrzebny jest JDK 22+. Na komputerze docelowym nie trzeba niczego instalować
(Windows 10/11 64-bit).
