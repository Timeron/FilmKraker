# FilmKraker – instrukcja

FilmKraker to program do przycinania filmów MP4 w Windows. Pozwala uciąć początek i koniec filmu,
wyciąć dowolne fragmenty ze środka i zapisać wynik jako nowy plik `CUT_<nazwa>.mp4`.

**Spis treści**

1. [Uruchomienie aplikacji](#1-uruchomienie-aplikacji)
2. [Obsługa aplikacji](#2-obsługa-aplikacji)
3. [Tworzenie paczki ZIP (deploy)](#3-tworzenie-paczki-zip-deploy)
4. [Uruchamianie z kodu źródłowego (dla programisty)](#4-uruchamianie-z-kodu-źródłowego-dla-programisty)
5. [Rozwiązywanie problemów](#5-rozwiązywanie-problemów)

---

## 1. Uruchomienie aplikacji

### Wymagania

- Windows 10 lub Windows 11, **64-bitowy**.
- Nic więcej. Java i FFmpeg są dołączone do aplikacji, więc niczego nie trzeba instalować.

### Pierwsze uruchomienie

1. Pobierz plik `FilmKraker-<wersja>-windows-x64.zip`. Jak go utworzyć, opisuje
   [rozdział 3](#3-tworzenie-paczki-zip-deploy).
2. Kliknij go prawym przyciskiem → **Wyodrębnij wszystkie…** i wybierz dowolne miejsce,
   np. `Dokumenty`. Powstanie folder `FilmKraker`:

   ```
   FilmKraker\
   ├── FilmKraker.exe   ← ten plik uruchamia aplikację
   ├── app\             ← program, JavaFX i FFmpeg
   ├── runtime\         ← wbudowana Java
   └── CZYTAJ.txt       ← skrócona instrukcja
   ```

3. Uruchom **`FilmKraker.exe`**.

> **Ważne:** `FilmKraker.exe` działa tylko razem z folderami `app` i `runtime`. Nie przenoś samego
> pliku `.exe`. Przenoś cały folder `FilmKraker` albo zrób do pliku `.exe` skrót
> (prawy przycisk → *Wyślij do* → *Pulpit (utwórz skrót)*).

Przy pierwszym uruchomieniu:

- Windows może pokazać okno **„System Windows ochronił ten komputer”**, bo aplikacja nie ma
  podpisu cyfrowego. Kliknij **Więcej informacji** → **Uruchom mimo to**. Komunikat pojawia się tylko raz.
- Start trwa kilka sekund dłużej, bo FFmpeg jest wtedy rozpakowywany do
  `%LOCALAPPDATA%\FilmKraker`. Kolejne uruchomienia są szybsze.

### Sposoby otwierania filmu

| Sposób | Jak |
|---|---|
| Przycisk | **Otwórz film** w prawym górnym rogu okna |
| Przeciągnij i upuść na okno | przeciągnij plik MP4 z Eksploratora na okno programu |
| Przeciągnij na ikonę | upuść plik MP4 na `FilmKraker.exe` lub na jego skrót, a program uruchomi się od razu z tym filmem |
| *Otwórz za pomocą* | prawy przycisk na filmie → *Otwórz za pomocą* → *Wybierz inną aplikację* → wskaż `FilmKraker.exe` |

Obsługiwane pliki to `.mp4`, a także `.m4v` i `.mov`. Wynik zawsze jest zapisywany jako `.mp4`.

---

## 2. Obsługa aplikacji

![Okno startowe](img/01-start.png)

### Wygląd okna

![Edycja filmu](img/02-edycja.png)

Od góry:

1. **Pasek górny:** nazwa, długość i rozmiar otwartego filmu, przycisk **✕** zamykający film,
   **ocena** w gwiazdkach oraz przycisk **Otwórz film**.
2. **Podgląd:** obraz filmu w miejscu wskaźnika odtwarzania.
3. **Panel edycji:**
   - przycisk ▶ (odtwórz/pauza) i aktualny czas,
   - przyciski **Początek**, **Koniec**, **Wytnij fragment**, **Podgląd wyniku**, **Resetuj** (↻),
   - **oś czasu** z uchwytami,
   - kafelki **Zakres**, **Wycięcia**, **Długość wyniku**, **Szacowany rozmiar**, **Oszczędność** oraz lista wycięć.
4. **Pasek zapisu:** tryb zapisu, opcja usunięcia oryginału i przycisk **Zapisz jako CUT_…**.
   Pod nim jest wiersz z komunikatami.

### Oś czasu

![Oś czasu](img/03-os-czasu.png)

| Element | Znaczenie |
|---|---|
| Fioletowy pas między uchwytami ‹ › | fragment filmu, który zostanie zapisany |
| Zakreskowane, przyciemnione pola po bokach | początek i koniec, które zostaną ucięte |
| Czerwone zakreskowane pole | fragment wycinany ze środka filmu |
| Biała linia z kółkiem | aktualna pozycja (wskaźnik odtwarzania) |
| Cienkie białe kreski z rombem ◆ | klatki kluczowe (tylko po włączeniu **Klatki kluczowe**) |
| Żółte pole | nadmiar, który tryb **Szybki** zachowa przed początkiem fragmentu (tylko po włączeniu **Klatki kluczowe**) |

**Kliknięcie** na osi czasu przenosi wskaźnik w to miejsce. **Przeciąganie** po osi pozwala
przewijać film.

### Przycinanie początku i końca

**Myszą:** chwyć lewy uchwyt **‹** i przesuń go w prawo, żeby uciąć początek, albo chwyć prawy
uchwyt **›** i przesuń go w lewo, żeby uciąć koniec.

W trakcie przeciągania:

- podgląd pokazuje **stopklatkę** z miejsca, w którym jest uchwyt,
- nad uchwytem widać dokładny czas, np. `00:01.701`.

**Dokładnie, klawiaturą:**

1. Ustaw wskaźnik w odpowiednim miejscu: kliknij na osi, a potem dopasuj strzałkami **←/→**
   co 0,1 s.
2. Naciśnij **I** (lub przycisk **Początek**), żeby ustawić tu początek, albo **O**
   (lub przycisk **Koniec**), żeby ustawić tu koniec.

### Wycinanie fragmentu ze środka

1. Ustaw wskaźnik tam, gdzie ma się zaczynać wycinany fragment.
2. Naciśnij **X** albo przycisk **Wytnij fragment**. Pojawi się czerwone pole. Domyślnie ma
   długość 10% filmu, ale nie więcej niż 5 sekund.
3. Dopasuj je na osi czasu:
   - przeciągnij **krawędź** pola, żeby zmienić jego początek lub koniec,
   - przeciągnij **środek** pola, żeby przesunąć cały fragment.

Wycięć może być dowolnie dużo. Każde widać też jako etykietę pod osią czasu, np.
`✂ 00:03.983 – 00:04.983 ✕`. Kliknięcie etykiety przenosi do tego fragmentu.

Wycięcie usuniesz na jeden z trzech sposobów:

- przyciskiem **✕** na etykiecie,
- prawym przyciskiem myszy na czerwonym polu → **Usuń to wycięcie**,
- zaznaczając je kliknięciem i naciskając **Delete**.

Przycisk **Resetuj** (↻) usuwa wszystkie przycięcia i wycięcia naraz.

### Podgląd i odtwarzanie

- **▶ / Spacja:** odtwarzanie i pauza.
- **Prędkość** (pole obok czasu): wybierz z listy `0.5x`, `1x`, `1.5x`, `2x`, `4x` albo wpisz
  własną wartość od 0,1 do 8 (np. `3`, `2,5` lub `2.5x`) i naciśnij **Enter**. Klawisze **[** / **]**
  zmieniają prędkość o krok, **\\** przywraca normalną. Prędkość dotyczy tylko podglądu, nie zapisu.
- **Podgląd wyniku:** po włączeniu odtwarzanie pomija ucięty początek, koniec i wycięte fragmenty.
  Widzisz wtedy dokładnie to, co trafi do pliku.
- Kafelek **Długość wyniku** pokazuje, ile będzie trwał zapisany film.
- Kafelek **Szacowany rozmiar** pokazuje przybliżony rozmiar zapisanego pliku i jego procent względem
  oryginału (więcej w punkcie [Szacowany rozmiar](#szacowany-rozmiar)).
- Kafelek **Oszczędność** pokazuje, ile miejsca na dysku zyskasz względem oryginału, np.
  `≈ 11 MB (34%)` (na zielono). Jeśli wynik byłby większy od oryginału, pokazuje `brak (+… MB)` na żółto.

### Znaczniki

**Ctrl+Spacja** stawia na osi czasu znacznik (turkusowa chorągiewka) dokładnie w chwili naciśnięcia,
także w trakcie odtwarzania. Dzięki temu możesz oglądać film, nawet przyspieszony, i zaznaczać
miejsca do cięcia „w locie”.

- **,** / **.** przenoszą wskaźnik do poprzedniego / następnego znacznika.
- Uchwyty początku i końca, krawędzie wycięć i wskaźnik **przyklejają się** do znacznika, gdy
  przeciągasz je w jego pobliżu. Łatwo więc ustawić cięcie dokładnie w zaznaczonym miejscu.
- Najechanie na znacznik pokazuje jego numer i czas. Prawy przycisk myszy na znaczniku otwiera menu
  **Usuń ten znacznik** / **Usuń wszystkie znaczniki**.
- Znaczniki nie wpływają na zapisany plik. Przycisk **Resetuj** ich nie usuwa; znikają po zamknięciu
  lub zmianie filmu.

### Klatki kluczowe

Przycisk **◆ Klatki kluczowe** pokazuje na osi czasu miejsca, w których tryb **Szybki** może
naprawdę przyciąć film. W wierszu komunikatów pojawia się też informacja, ile jest klatek
kluczowych i co ile sekund występują.

W trybie **Szybkim** każdy zachowany fragment zaczyna się od najbliższej wcześniejszej klatki
kluczowej. **Żółte pole** pokazuje, ile filmu zostanie zachowane ponad zaznaczenie:

- żółte pole przed lewym uchwytem oznacza, że film zacznie się wcześniej, niż zaznaczono,
- żółte pole na końcu wycięcia oznacza, że ta część wycinanego fragmentu zostanie jednak w filmie.

Jak ciąć dokładnie w trybie Szybkim: ustaw lewy uchwyt i końce wycięć **dokładnie na białych
kreskach**, wtedy żółte pola znikną. Jeśli cięcie musi wypaść między klatkami kluczowymi,
wybierz tryb **Dokładny**.

Koniec fragmentu (prawy uchwyt i początek wycięcia) jest w obu trybach dokładny co do klatki.

### Skróty klawiszowe

| Klawisz | Działanie |
|---|---|
| **Spacja** | odtwórz / pauza |
| **Ctrl + Spacja** | postaw znacznik w bieżącej chwili (także w trakcie odtwarzania) |
| **,** / **.** | skok do poprzedniego / następnego znacznika |
| **[** / **]** / **\\** | wolniej / szybciej / normalna prędkość |
| **←** / **→** | wskaźnik o 0,1 s w tył / w przód |
| **Shift + ←/→** | o 1 s |
| **Ctrl + ←/→** | o 5 s |
| **Home** / **End** | skok na początek / koniec zakresu |
| **I** | ustaw początek w miejscu wskaźnika |
| **O** | ustaw koniec w miejscu wskaźnika |
| **X** | dodaj wycięcie od miejsca wskaźnika |
| **Delete** | usuń zaznaczone wycięcie |
| **1**–**5** / **0** | ustaw ocenę w gwiazdkach / usuń ocenę |
| **Esc** | zamknij wczytany film od razu, bez pytania (zaznaczone cięcia przepadają) |
| **Ctrl + W** | zamknij wczytany film (jeśli są zaznaczone cięcia, program najpierw zapyta) |

### Zapisywanie

1. Wybierz **tryb zapisu**:

   | Tryb | Dokładność cięcia | Szybkość | Jakość |
   |---|---|---|---|
   | **Szybki (bez rekompresji)** – domyślny | do najbliższej klatki kluczowej, więc cięcie może wypaść do kilku sekund wcześniej | bardzo szybko | bez żadnej straty |
   | **Dokładny (z rekompresją)** | co do klatki | wolniej, bo film jest kodowany od nowa | bardzo wysoka (H.264, CRF 18) |

2. Opcjonalnie zaznacz **Usuń oryginał po udanym zapisie (do Kosza)**.
3. Kliknij **Zapisz jako CUT_<nazwa>.mp4**.

Nowy plik powstaje **w tym samym folderze co oryginał**, z przedrostkiem `CUT_`,
np. `Wakacje.mp4` → `CUT_Wakacje.mp4`. Jeśli taki plik już istnieje, program zapyta,
czy go zastąpić. W trakcie zapisu widać pasek postępu, a przycisk **Anuluj** przerywa zapis.

**Bezpieczeństwo oryginału:**

- Film jest najpierw zapisywany jako plik tymczasowy `CUT_<nazwa>.mp4.part`. Docelową nazwę
  dostaje dopiero wtedy, gdy zapis się uda i program sprawdzi wynik (czy zawiera obraz i czy ma
  właściwą długość).
- Oryginał jest usuwany **tylko** przy zaznaczonej opcji i **tylko** po poprawnym zapisie.
  Trafia do **Kosza**, więc można go przywrócić.
- Przy błędzie lub anulowaniu oryginał zostaje nietknięty, a plik tymczasowy jest usuwany.

Po zapisie z usunięciem oryginału program od razu otwiera nowy plik `CUT_…`.

### Ocena w gwiazdkach

Na górnym pasku, obok nazwy pliku, możesz ocenić film od 1 do 5 gwiazdek: kliknij gwiazdkę
albo naciśnij klawisz **1**–**5**. Ponowne kliknięcie tej samej gwiazdki lub klawisz **0** usuwa ocenę.

Ocena jest zapisywana **w nazwie pliku** jako znaki `+` na jej końcu, tyle, ile gwiazdek:

| Plik | Ocena | Wynik |
|---|---|---|
| `Wakacje.mp4` | ★★★ | `Wakacje+++.mp4` |
| `Wakacje+++++.mp4` | ★★ | `Wakacje++.mp4` (istniejące `+` są zastępowane) |
| `Wakacje++.mp4` | brak | `Wakacje.mp4` |

Po otwarciu pliku, którego nazwa kończy się znakami `+`, gwiazdki ustawiają się automatycznie.

- **Film przycięty:** ocena trafia do nazwy nowego pliku, np. `CUT_Wakacje+++.mp4`.
- **Film bez przycięć, zmieniona tylko ocena:** przycisk zapisu zmienia się na
  **Zmień nazwę na …**. Kliknięcie zmienia tylko nazwę oryginału, bez kopiowania filmu i bez
  przedrostka `CUT_`. Opcja usuwania oryginału jest wtedy nieaktywna. Jeśli plik o nowej nazwie
  już istnieje, program niczego nie nadpisze.

### Szacowany rozmiar

Kafelek **Szacowany rozmiar**, np. `≈ 45 MB (38%)`, aktualizuje się przy każdej zmianie zaznaczenia
i trybu zapisu. Po najechaniu myszą dymek wyjaśnia, jak został policzony.

| Tryb | Jak jest liczony | Dokładność |
|---|---|---|
| **Szybki** | suma rzeczywistych rozmiarów danych w zachowanych fragmentach, łącznie z nadmiarem do klatek kluczowych | ok. ±2% |
| **Dokładny** | po wybraniu trybu program koduje w tle 3 krótkie próbki filmu (kilka sekund, napis „obliczanie…”) i na ich podstawie przelicza całość | zwykle ±5%, czasem więcej |

Wynik powyżej 100% jest możliwy:

- w trybie **Dokładnym**, gdy oryginał był już mocno skompresowany, bo program koduje w wysokiej jakości;
- w trybie **Szybkim** z wycięciami w środku, gdy klatki kluczowe są rzadkie. Kolejny fragment
  zaczyna się wtedy od klatki kluczowej sprzed wycięcia, więc część materiału **powtarza się**
  w wyniku. Widać to po włączeniu **Klatek kluczowych** jako długie żółte pole. W takiej sytuacji
  użyj trybu **Dokładnego**.

---

## 3. Tworzenie paczki ZIP (deploy)

Paczka ZIP to gotowa do rozesłania wersja programu. Wystarczy ją rozpakować i uruchomić
`FilmKraker.exe`.

### Wymagania na komputerze, na którym budujesz

- Windows 10/11 64-bit.
- **JDK 22 lub nowszy**, np. Oracle JDK albo Eclipse Temurin. Zawiera narzędzie `jpackage`, które
  tworzy plik `.exe`. Jeśli masz kilka wersji Javy, ustaw zmienną `JAVA_HOME` na JDK 22+.
- Dostęp do internetu przy pierwszym budowaniu: Maven pobiera wtedy biblioteki, w tym FFmpeg
  (ok. 30 MB).
- Instalowanie Mavena **nie jest potrzebne**, bo projekt zawiera Maven Wrapper (`mvnw.cmd`).

### Budowanie paczki

W folderze projektu uruchom:

```bat
deploy.bat
```

Możesz kliknąć plik dwukrotnie w Eksploratorze albo uruchomić go w konsoli `cmd`/PowerShell.

Skrypt wykonuje kolejno:

| Krok | Co się dzieje |
|---|---|
| 1/5 | sprawdza, czy jest Java w wersji 22 lub nowszej |
| 2/5 | odczytuje wersję aplikacji z `pom.xml` (`<version>`) |
| 3/5 | zamyka uruchomiony FilmKraker, bo blokowałby pliki w `target\` |
| 4/5 | `mvnw clean package -Pexe`: kompilacja, testy, `FilmKraker.exe` przez `jpackage` |
| 5/5 | pakuje folder `target\dist\FilmKraker` do ZIP i kopiuje go do wspólnego folderu wydań |

Wynik:

```
release\FilmKraker-<wersja>-windows-x64.zip     (ok. 65 MB)
C:\__Programowanie\__Projekty\__Releases\FilmKraker-<wersja>-windows-x64.zip   (kopia)
```

Folder wydań można zmienić zmienną środowiskową `RELEASES_DIR`, np.
`set RELEASES_DIR=D:\Wydania` przed uruchomieniem `deploy.bat`. Jeśli folder nie istnieje,
skrypt go utworzy.

Przy błędzie skrypt wypisuje jego powód, kończy się z kodem 1 i paczka nie powstaje.

### Wersja aplikacji

Numer wersji ma postać `GŁÓWNA.POBOCZNA.POPRAWKA`, np. `1.0.7`, a jedynym źródłem jest `pom.xml`:

```xml
<version>1.0.7</version>
```

Ten numer widać w kilku miejscach:

- w aplikacji: plakietka `v1.0.7` obok logo (w dymku jest też data budowania) oraz tytuł okna
  `FilmKraker 1.0.7`,
- w nazwie paczki: `FilmKraker-1.0.7-windows-x64.zip`,
- we właściwościach pliku `FilmKraker.exe` (prawy przycisk → Właściwości → Szczegóły).

#### Automatyczne podbijanie wersji przy każdym commicie

Hook gita `.githooks/pre-commit` przy każdym commicie zwiększa ostatnią cyfrę wersji
(`1.0.7` → `1.0.8`) i dołącza zmieniony `pom.xml` do commita. Inne, niezatwierdzone zmiany
w `pom.xml` nie trafiają do commita.

Hook trzeba **włączyć raz w każdej kopii repozytorium**, np. po `git clone`:

```bat
git config core.hooksPath .githooks
```

Wersja **nie** jest podbijana, gdy:

| Sytuacja | Po co |
|---|---|
| w commicie ręcznie zmieniono wersję w `pom.xml` | żeby zmienić wersję główną lub poboczną: ustaw np. `1.1.0` albo `2.0.0`, a kolejne commity dadzą `1.1.1`, `1.1.2`… |
| trwa merge, rebase albo cherry-pick | żeby nie podbijać wersji przy przepisywaniu historii |
| `set SKIP_VERSION_BUMP=1` (cmd) lub `SKIP_VERSION_BUMP=1 git commit …` (bash) | jednorazowe pominięcie |
| `git commit --no-verify` | git pomija wtedy wszystkie hooki; przydatne np. przy `git commit --amend`, żeby nie podbić wersji drugi raz |
| do commita nic nie dodano | git i tak nie utworzy commita |

#### Historia zmian (release notes)

Zmiany w kolejnych wersjach opisuje plik [`RELEASE_NOTES.md`](../RELEASE_NOTES.md). Trafia on także
do paczki ZIP. Przy każdej zmianie w aplikacji:

1. Dopisz opis zmian w sekcji `## [Niewydane]` na górze listy (jeśli jej nie ma, dodaj ją), w kategoriach
   **Dodano**, **Zmieniono**, **Poprawiono**, **Usunięto**.
2. Zrób commit razem z tym plikiem. Hook zamieni nagłówek `## [Niewydane]` na
   `## [<nowa wersja>] - <data>`, więc numer w historii zawsze zgadza się z wersją aplikacji.

Jeśli commit zmienia kod w `src/`, a w `RELEASE_NOTES.md` brakuje sekcji `## [Niewydane]`, hook wypisze
przypomnienie, ale commita nie zablokuje.

### Budowanie samego folderu z `.exe` (bez ZIP)

```bat
mvnw clean package -Pexe
```

Wynik trafia do `target\dist\FilmKraker\FilmKraker.exe`, razem z folderami `app` i `runtime`.

### Udostępnienie paczki na GitHubie

Folder `release\` jest w `.gitignore`, więc ZIP-y nie trafiają do repozytorium. Żeby udostępnić
paczkę do pobrania:

1. Wejdź na stronę repozytorium → **Releases** → **Draft a new release**.
2. Utwórz tag, np. `v1.0.0`, i wpisz tytuł.
3. Przeciągnij plik ZIP z folderu `release\` w pole *Attach binaries* → **Publish release**.

---

## 4. Uruchamianie z kodu źródłowego (dla programisty)

### Z konsoli

```bat
mvnw javafx:run
```

### Z IntelliJ IDEA

Uruchom klasę **`com.timeron.filmkraker.Launcher`** (metoda `main`). Opcjonalnie w
*Run Configuration* → *VM options* dodaj `--enable-native-access=ALL-UNNAMED`, żeby nie
wyświetlało się ostrzeżenie Javy przy ciemnym pasku tytułu.

### Testy

```bat
mvnw test
```

### Struktura projektu

```
src/main/java/com/timeron/filmkraker/
├── Launcher.java        punkt startowy (main)
├── AppInfo.java         wersja i data budowania (z version.properties)
├── FilmKrakerApp.java   okno główne, obsługa zdarzeń, zapis
├── TimelineView.java    oś czasu z uchwytami i wycięciami
├── PreviewPane.java     podgląd (odtwarzacz JavaFX / stopklatki z FFmpeg)
├── CutModel.java        model: przycięcie, wycięcia, obliczanie fragmentów
├── Exporter.java        generowanie pliku wynikowego przez FFmpeg
├── Ffmpeg.java          odnajdywanie FFmpeg, odczyt informacji, stopklatki
├── Icons.java           ikony wektorowe
└── WindowsTheme.java    ciemny pasek tytułu okna w Windows
src/main/resources/com/timeron/filmkraker/app.css   motyw graficzny
src/main/resources/com/timeron/filmkraker/version.properties   wersja wpisywana przez Mavena
src/dist/CZYTAJ.txt      instrukcja dołączana do paczki ZIP
deploy.bat               budowanie paczki ZIP
.githooks/pre-commit     automatyczne podbijanie wersji przy commicie
```

---

## 5. Rozwiązywanie problemów

| Problem | Rozwiązanie |
|---|---|
| „System Windows ochronił ten komputer” | **Więcej informacji** → **Uruchom mimo to**. Aplikacja nie ma podpisu cyfrowego. |
| „Failed to launch JVM” albo `.exe` się nie uruchamia | Plik `.exe` został przeniesiony bez folderów `app` i `runtime`. Rozpakuj ponownie cały folder `FilmKraker`. |
| Przycisk ▶ jest nieaktywny, a w komunikacie jest „Tylko podgląd stopklatek” | Odtwarzacz Windows nie obsługuje tego formatu, np. HEVC/H.265 z nowszych telefonów, albo Windows jest w wersji „N” bez kodeków. Przycinanie i zapis działają normalnie. W wersji „N” zainstaluj *Media Feature Pack* (Ustawienia → Aplikacje → Funkcje opcjonalne). |
| Zapisany film jest trochę dłuższy niż zaznaczony zakres | Użyto trybu **Szybkiego**, który tnie na klatkach kluczowych. Do cięcia co do klatki użyj trybu **Dokładnego**. |
| „Nie udało się usunąć oryginału” | Plik jest otwarty w innym programie albo nie ma uprawnień do folderu. Przycięta kopia jest zapisana poprawnie, a oryginał usuń ręcznie. |
| Błąd zapisu | Kliknij szczegóły w oknie błędu, bo jest tam komunikat FFmpeg. Częste przyczyny to brak miejsca na dysku i brak uprawnień do zapisu w folderze filmu. Oryginał zawsze zostaje nietknięty. |
| `deploy.bat`: „Wymagane JDK 22 lub nowsze” | Zainstaluj JDK 22+ i ustaw `JAVA_HOME` na jego folder, np. `C:\Program Files\Java\jdk-23`. |
| `deploy.bat`: błąd usuwania `target\…` | Folder jest zablokowany przez program, np. otwarty w Eksploratorze albo uruchomiony z `target\dist`. Zamknij go i uruchom skrypt ponownie. |
