# FilmKraker

Przycinanie filmów MP4 (JavaFX + wbudowany FFmpeg).

## Paczka do dystrybucji (ZIP)

```
deploy.bat
```

Skrypt zbuduje aplikację i utworzy `release/FilmKraker-<wersja>-windows-x64.zip`. W środku jest
folder `FilmKraker/` z `FilmKraker.exe`, własną Javą, FFmpeg i instrukcją `CZYTAJ.txt`. Po
rozpakowaniu działa na Windows 10/11 64-bit bez żadnej instalacji. Do budowania potrzebny jest JDK 22+.

## Budowanie `.exe`

```
mvnw clean package -Pexe
```

Wynik: `target/dist/FilmKraker/FilmKraker.exe`. Do działania potrzebny jest cały folder
`target/dist/FilmKraker` (zawiera własną Javę i FFmpeg), więc kopiuj lub pakuj go w całości.
Nic nie trzeba instalować.

Uruchomienie w trakcie pracy nad kodem: `mvnw javafx:run`.

## Obsługa

- Otwieranie: przycisk „Otwórz…”, przeciągnięcie pliku na okno albo przeciągnięcie pliku na `FilmKraker.exe`.
- Żółte uchwyty `[` `]` przycinają początek i koniec. Podczas przeciągania podgląd pokazuje klatkę z tego miejsca.
- „✂ Wytnij fragment” (klawisz X) dodaje czerwony fragment do wycięcia ze środka filmu.
  Jego krawędzie i całe pole można przeciągać, a prawy klik albo Delete go usuwa.
- „Podgląd wyniku” podczas odtwarzania pomija fragmenty, które zostaną usunięte.
- Klawisze: Spacja (odtwórz/pauza), ←/→ (±0,1 s, z Shift ±1 s, z Ctrl ±5 s), I/O (początek/koniec w miejscu wskaźnika).
- Zapis tworzy `CUT_<nazwa>.mp4` obok oryginału. Plik powstaje najpierw jako `.part` i dostaje docelową
  nazwę dopiero po sprawdzeniu. Oryginał jest usuwany (do Kosza) tylko wtedy, gdy zaznaczono tę opcję
  i zapis się udał.
- Tryby zapisu: **Dokładny** tnie co do klatki, ale koduje film od nowa. **Szybki** kopiuje strumienie bez
  utraty jakości, ale tnie na najbliższej klatce kluczowej.
