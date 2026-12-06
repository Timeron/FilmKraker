# FilmKraker – historia zmian

Najnowsze wersje są na górze. Numer wersji jest widoczny w aplikacji (plakietka obok nazwy)
i w nazwie paczki ZIP.

> **Dla osób rozwijających projekt:** zmiany do najbliższej wersji dopisuj w sekcji
> `## [Niewydane]` (na samej górze listy). Przy commicie hook `.githooks/pre-commit` podbija wersję
> i zamienia ten nagłówek na `## [<nowa wersja>] - <data>`. Kategorie: **Dodano**, **Zmieniono**,
> **Poprawiono**, **Usunięto**.

## [1.0.10] - 2026-12-06

### Zmieniono
- Aplikacja zużywa ok. 3,5 razy mniej pamięci (ok. 310 MB zamiast ok. 1 GB) przy tej samej
  wydajności: biblioteki FFmpeg nie są już ładowane do procesu aplikacji, a Java korzysta
  z oszczędniejszego odśmiecacza pamięci.
- FFmpeg jest rozpakowywany do `%LOCALAPPDATA%\FilmKraker` (wcześniej `%USERPROFILE%\.javacpp\cache`,
  ten folder można usunąć).

### Dodano
- Historia zmian (ten plik), dołączana także do paczki ZIP.

## [1.0.9] - 2026-12-06

### Dodano
- Prędkość odtwarzania: `0.5x`, `1x`, `1.5x`, `2x`, `4x` z listy albo własna wartość od 0,1 do 8;
  skróty **[** / **]** (wolniej / szybciej) i **\\** (normalna prędkość).
- Znaczniki na osi czasu: **Ctrl+Spacja** stawia znacznik dokładnie w chwili naciśnięcia, także
  w trakcie odtwarzania. **,** / **.** przeskakują między znacznikami, uchwyty i wskaźnik
  przyklejają się do nich, a prawy przycisk myszy usuwa znacznik.

## [1.0.8] - 2026-12-06

### Dodano
- Folder `appupdater/` z ikoną aplikacji.

## [1.0.7] - 2026-12-06

### Dodano
- Ikona aplikacji (klaps filmowy) w pliku exe, na pasku tytułu, pasku zadań i w oknach dialogowych.
- `deploy.bat` kopiuje gotową paczkę do wspólnego folderu wydań
  `C:\__Programowanie\__Projekty\__Releases` (zmienna `RELEASES_DIR`).

## [1.0.6] - 2026-12-03

### Dodano
- Ocena filmu w gwiazdkach (0–5, kliknięcie lub klawisze **0**–**5**), zapisywana jako znaki `+`
  na końcu nazwy pliku. Ocena jest odczytywana z nazwy przy otwieraniu.
- Gdy zmieniono tylko ocenę, przycisk zapisu zmienia nazwę oryginału zamiast tworzyć kopię.

## [1.0.5] - 2026-12-03

### Dodano
- Kafelek **Oszczędność**: ile miejsca zwolni przycięty plik (albo o ile będzie większy).

### Zmieniono
- **Esc** zamyka film od razu, bez pytania (Ctrl+W i przycisk ✕ nadal pytają, jeśli są zaznaczone cięcia).

## [1.0.4] - 2026-12-03

### Dodano
- Zamykanie wczytanego filmu: przycisk ✕ przy nazwie pliku, **Esc** i **Ctrl+W**.

## [1.0.3] - 2026-12-02

### Dodano
- Kafelek **Szacowany rozmiar** pliku wynikowego (tryb Szybki: z rzeczywistych rozmiarów danych,
  tryb Dokładny: z zakodowanych próbek) i rozmiar oryginału na górnym pasku.

## [1.0.2] - 2026-12-02

### Dodano
- Przełącznik **Klatki kluczowe**: klatki kluczowe na osi czasu i żółte pola nadmiaru w trybie Szybkim.

### Zmieniono
- Domyślny tryb zapisu to **Szybki (bez rekompresji)**.

### Poprawiono
- Podgląd czasem pokazywał złą lub uszkodzoną klatkę tuż po otwarciu pliku.

## [1.0.1] - 2026-12-02

### Dodano
- Widoczny numer wersji w aplikacji i automatyczne podbijanie wersji przy każdym commicie.

## [1.0.0] - 2026-12-02

Pierwsza wersja.

### Dodano
- Przycinanie początku i końca filmu MP4 suwakami oraz wycinanie fragmentów ze środka.
- Podgląd stopklatki podczas przeciągania, odtwarzanie i **Podgląd wyniku**.
- Zapis do `CUT_<nazwa>.mp4` w trybie Szybkim (bez rekompresji) lub Dokładnym (z rekompresją),
  z opcją usunięcia oryginału do Kosza tylko po udanym zapisie.
- Otwieranie plików przeciągnięciem na okno.
- Nowoczesny ciemny motyw.
- Uruchamianie z pliku `FilmKraker.exe` bez instalacji (wbudowana Java i FFmpeg) oraz skrypt
  `deploy.bat` tworzący paczkę ZIP.
- Instrukcja obsługi (`docs/INSTRUKCJA.md`).
