# Raport audytu — YTMLite / „Muzyka" (Android)

Data: 2026-11-26 · Lokalizacja: `I:\Dev\YTMLite-Android`

Oznaczenia: **[F]** fakt sprawdzony w kodzie lub teście · **[P]** przypuszczenie / ryzyko · **[T]** sprawdzone uruchomieniem.

## 1. Aktualny stan projektu

- [F] Lekki klient YouTube Music: Kotlin, Jetpack Compose, Media3 (ExoPlayer + `MediaSessionService`), OkHttp, Coil. ~3,4 tys. linii, **bez testów** i **bez git**.
- [F] Budował się przed zmianami (`assembleDebug` OK). `lintDebug` kończył się **8 błędami** (istniejącymi wcześniej).
- Założyłem repozytorium z commitem „Stan wyjściowy przed audytem" i `.gitignore` (build, `.gradle`, `*.apk`, `local.properties`). Moje zmiany są niezatwierdzone. Kopia: `I:\Dev\YTMLite-Android-kopia-2026-11-26.tgz`. **`Muzyka.apk` nie został nadpisany** — nowy APK zbudujesz `build.bat`.

## 2. Architektura

- `net/Yt.kt` — nieoficjalne API InnerTube: klient `WEB_REMIX` do przeglądania/wyszukiwania, klient `VISIONOS` do adresów audio; `Auth.kt` — ciasteczka Google z logowania w WebView, podpis `SAPISIDHASH`; `Parser.kt` — mapowanie odpowiedzi na `Item`.
- `data/AudioCache.kt` — przed odtworzeniem pobiera **cały plik m4a** kawałkami 1 MB (4 równolegle), cache 400 MB; `Downloads.kt` — utwory offline; `Moods.kt` — nastroje synchronizowane przez prywatne playlisty (scalanie 3-drogowe); `Stats.kt` — zgłaszanie odsłuchów do historii konta.
- `player/Playback.kt` — kolejka, losowanie, powtarzanie, radio na końcu kolejki, szybkie oznaczanie; `PlaybackService.kt` — ExoPlayer w serwisie z sesją multimedialną (powiadomienie, ekran blokady, słuchawki, fokus audio, pauza po odłączeniu słuchawek).
- `ui/*` — nawigacja z trzema stosami (Główna, Szukaj, Biblioteka), pełny odtwarzacz z kolejką (przeciąganie) i tekstem.

**Ważne zastrzeżenie [F]:** aplikacja działa na nieoficjalnym API, podszywa się pod klienta visionOS, pobiera audio do plików (także offline) i równoległymi zakresami omija dławienie prędkości. To jest sprzeczne z regulaminem YouTube i z zasadą „nie omijaj zabezpieczeń". **Nie rozwijałem ani nie „usprawniałem" tych mechanizmów.** Zmiany dotyczyły stabilności odtwarzacza, danych użytkownika i wyboru ścieżki spośród tych, które serwis sam zwraca. [P] Każda zmiana po stronie YouTube może w dowolnej chwili wyłączyć odtwarzanie.

## 3. Najważniejsze funkcje

Główna z chipami nastrojów YouTube, wyszukiwanie z podpowiedziami i filtrami (utwory/filmy/albumy/wykonawcy/playlisty), albumy, playlisty, wykonawcy (losowo/radio), biblioteka (polubione, albumy, wykonawcy, historia, pobrane, kolejka), polubienia, tekst piosenki, kolejka z „zagraj następny"/„dodaj", radio, pobieranie offline, nastroje z filtrowaniem odtwarzania, odtwarzanie w tle z powiadomieniem i ekranem blokady.

## 4. Znalezione błędy

| Prio | Miejsce | Przyczyna | Skutek | Stan |
|---|---|---|---|---|
| **P0** | `Moods.sync` (zgłoszone przez użytkownika po audycie) | start aplikacji bez sieci: nieudany odczyt konta szedł do `finally` z zapisanym `synced = true` i pustym `onAccount` (nie jest zapisywany na dysku) → lokalna mapa nastrojów czyszczona i zapisana, `baseline` pełny. Kolejna synchronizacja widziała „lokalnie brak, w baseline jest" i zamieniała to na usunięcia | **wszystkie nastroje usunięte z playlist na koncie** (nieodwracalne po stronie YouTube); ten sam efekt przy zerwaniu sieci w trakcie odczytu playlist; dodatkowo `set()` po nieudanym starcie mógł tworzyć duplikaty playlist | **naprawione** — odczyt konta do zmiennych tymczasowych, stan lokalny zmienia się tylko po pełnym odczycie w tej sesji (`accountKnown`); brak utworu lokalnie nigdy nie jest usunięciem (usunięcia tylko z kolejki — z `set()`); brak wszystkich trzech playlist przy niepustym `baseline` przerywa synchronizację; błąd synchronizacji widoczny pod nagłówkiem playlisty |
| P1 | `Playback.toggle/next/prev/seek/jump` | po pauzie i usunięciu aplikacji z ostatnich serwis robi `stopSelf()`, `player` = null, ale kolejka zostaje w pamięci procesu | mini odtwarzacz pokazuje utwór, **przyciski nic nie robią** | **naprawione** — kolejka wraca do nowego serwisu w tym samym miejscu, potem wykonuje się akcja |
| P1 | `Playback.onPlayerError` | każdy błąd = przeskok do następnego (do 5 razy co 1,2 s) | przy utracie sieci aplikacja **przewijała 5 utworów** i gubiła miejsce | **naprawione** — błąd sieci ponawia ten sam utwór (2, 4, 8, 15, 30, 30 s), potem czeka na „odtwórz"; inne błędy jak dotąd |
| P1 | `AndroidManifest.xml` (brak reguł kopii) | `allowBackup` domyślnie włączony | **ciasteczka sesji Google** (pełny dostęp do konta) trafiały do kopii w chmurze i na nowy telefon; pobrane utwory >25 MB blokowały całą kopię w chmurze | **naprawione** — reguły `data_extraction_rules.xml` / `backup_rules.xml` |
| P1 | wylogowanie (`Screens.kt`, `Moods`) | czyszczona była tylko mapa nastrojów w pamięci | kolejka zmian i stan bazowy zostawały na dysku → po zalogowaniu na **inne konto** synchronizacja wysłałaby tam cudze nastroje | **naprawione** — `Moods.reset()` pod blokadą + **potwierdzenie** wylogowania |
| P2 | `AudioCache.range` | dalszy kawałek przyjmowany także jako 200 | pełna odpowiedź zapisana od środka uszkodziłaby plik w cache | **zabezpieczone** (wymagane 206) |
| P2 | `Downloads.download` | błąd pobierania bez komunikatu | ikona po prostu wracała do „pobierz" | **naprawione** — komunikat „Nie udało się pobrać: …" |
| P2 | „Losowo" w Pobranych | ustawienie zmieniane bez zapisu | po restarcie inne niż ostatnio | **naprawione** |
| P2 | `PlayerUi.kt` | ikony sterowania bez opisów | TalkBack czytał „przycisk" | **naprawione** (Odtwórz/Pauza/Poprzedni/Następny) |
| P2 | `PlaybackService.kt`, `local.properties` | brak `@OptIn(UnstableApi)`, niezescapowany `:` | `lintDebug` kończył się błędem | **naprawione** — 0 błędów |
| P3 | wyszukiwarka | brak historii | każde wyszukanie od zera | **dodane** — 12 ostatnich, przy pustym polu, usuwanie pojedynczo/całości |

## 5. Słabe punkty i ryzyka

- [F] **`applicationId` = `com.maxmpz.audioplayer`** — to nazwa pakietu aplikacji Poweramp (komentarz: dla kategorii „Muzyka" w launcherze Nothing). Kolizja z prawdziwą aplikacją (nie da się mieć obu), ryzyko oznaczenia przez Play Protect. Zmiana = nowa aplikacja (utrata logowania, nastrojów lokalnych, pobranych) — **nie zmieniłem, to Twoja decyzja**; można to zrobić bez edycji kodu: `-PappId=…`.
- [F] Wersja release podpisana kluczem debug.
- [F] Odtwarzanie zaczyna się dopiero po pobraniu całego pliku — przy słabym łączu dłuższy start. Zmiana na strumieniowanie to przebudowa części, która dotyka mechanizmu pobierania — nie ruszałem.
- [P] Zależności: Media3 1.9 (dostępne 1.11), core-ktx 1.13.

## 6. Jakość dźwięku

- [F] Wcześniej: sztywno itag 140 (AAC ~128 kb/s), także jeśli serwis podał go w wersji **DRC** (ściśnięta dynamika).
- [F] Teraz: tylko AAC (`mp4a` — EC-3/AC-3 nie zdekodują się na wielu telefonach, co tłumaczy dawne preferowanie 140), wersja **nie-DRC**, ścieżka **domyślna** (nie dubbing), najwyższy bitrate. Bez konta wynik to zwykle nadal 140.
- [P] Nie potwierdziłem pomiarem, że klient visionOS w ogóle zwraca warianty DRC — to zabezpieczenie przed gorszym wariantem, **nie deklaruję słyszalnej poprawy**. Opus (WebM) nie został włączony: wymagałby zmian w Pobranych (.m4a) i weryfikacji na urządzeniu.

## 7. Wprowadzone poprawki

Wszystkie z tabeli w sekcji 4 oraz zmiana wyboru strumienia z sekcji 6.

## 8. Nowe lub ulepszone funkcje

Historia wyszukiwania; potwierdzenie wylogowania; odzyskiwanie odtwarzacza po zamknięciu serwisu; inteligentne ponawianie przy braku sieci z komunikatem w odtwarzaczu (znika, gdy muzyka wróci).

## 9. Przeprowadzone testy

- [T] Nowe testy JVM `PlaybackLogicTest`: **4/4** — wybór strumienia (AAC, pomijanie DRC, dubbingu i EC-3), rozpoznawanie braku sieci w łańcuchu przyczyn.
- [T] `MoodSyncTest`: **6/6** — utrata lokalnej kopii (cała i częściowa) przywraca stan z konta zamiast usuwać; jawne usunięcie z kolejki działa; niezakolejkowane dodania/zmiany są wysyłane; brak duplikatów w kolejce; usunięcie z innego urządzenia wygrywa. Ścieżka sieciowa (korutyny + InnerTube) nie ma testu jednostkowego — „brak zmian przy nieudanym odczycie" wynika ze struktury kodu (stan zmieniany tylko po `read = true`).
- [T] `assembleDebug` i `assembleRelease` (R8, minifikacja) OK; `lintDebug`: **0 błędów**, 20 ostrzeżeń (wersje zależności, styl).
- **Nie testowano na urządzeniu**: odtwarzanie, tło, ekran blokady, powiadomienia, słuchawki, przerwania audio — na tym komputerze nie ma telefonu ani emulatora. Ocena tych obszarów pochodzi z analizy kodu: sesja Media3, `setHandleAudioBecomingNoisy`, fokus audio i typ serwisu `mediaPlayback` są skonfigurowane poprawnie dla aktualnego Androida.

## 10. Problemy, które pozostały

- **Usuniętych nastrojów nie da się przywrócić z kodu**: YouTube nie ma cofania zmian w playlistach. Na tym komputerze nie znalazłem lokalnej kopii (`%APPDATA%\ytmlite` zawiera tylko pamięć podręczną strony YouTube Music). Jeśli wersja na PC trzyma nastroje lokalnie gdzie indziej i nie była uruchamiana od czasu awarii, może mieć ostatnią kopię — jej synchronizacja może ją jednak wyczyścić (konto pokazuje puste playlisty).
- Blokada „brak wszystkich playlist nastrojów" przy celowym usunięciu wszystkich trzech playlist z konta będzie zgłaszać błąd do czasu wylogowania (wylogowanie czyści stan nastrojów).
- Decyzja o `applicationId` (sekcja 5).
- Brak weryfikacji na telefonie — szczególnie dwóch poprawek P1 w odtwarzaczu (scenariusz: pauza → usuń z ostatnich → wróć → odtwórz; tryb samolotowy w trakcie utworu).
- `Parser.kt` (290 linii) i `Components.kt` przejrzałem pod kątem struktury, nie linia po linii.

## 11. Rekomendacje dalszego rozwoju

1. Przetestować na telefonie oba scenariusze P1 oraz P0 nastrojów (oznacz 2–3 utwory → tryb samolotowy → zamknij i otwórz aplikację → wyłącz tryb samolotowy → zamknij i otwórz → nastroje muszą zostać na playlistach), potem zbudować `build.bat`.
2. Zdecydować o nazwie pakietu.
3. Aktualizacja Media3 do 1.11 w osobnym kroku.
4. P3: ponawianie po powrocie sieci także przez `ConnectivityManager` (natychmiast, bez czekania na kolejną próbę).

---

## Redesign UI/UX (2026-11-26, druga część)

**Koncepcja „Nocturne":** nocne, granatowo-czarne tło, akcent z okładki grającego utworu płynnie przechodzący między utworami (cały interfejs zmienia barwę razem z muzyką), szeryfowe nagłówki jak we wkładce płyty (systemowy Noto Serif), szkło z włosową ramką zamiast pełnych kart. Wcześniej wygląd był bardzo zbliżony do oficjalnej aplikacji YouTube Music (białe przyciski, te same proporcje).

- [F] `ui/Theme.kt` (paleta, typografia, animowany akcent, szkło, animowany korektor), `ui/Root.kt` (tło z poświatą akcentu, pływająca szklana kapsuła nawigacji, komunikaty), `ui/Components.kt`, `ui/Screens.kt`, `ui/PlayerUi.kt` przebudowane bez zmian w logice odtwarzania i danych.
- [F] Mini odtwarzacz: kapsuła z okładką wirującą jak płyta winylowa (zatrzymuje się przy pauzie) i pierścieniem postępu.
- [F] Pełny odtwarzacz: okładka „oddycha" (cofa się przy pauzie), przycisk odtwarzania w kolorze akcentu z płynną zmianą ikony, grubszy pasek postępu z poświatą, kropki pod włączonym losowaniem/powtarzaniem, kolejka i tekst w arkuszu z przełącznikiem.
- [F] Grający utwór na listach i w kolejce oznaczony animowanym korektorem zamiast statycznej ikony.
- [F] Główna: data i powitanie szeryfem, imię w kolorze akcentu; Biblioteka: siatka kafli; Szukaj: tytuł i szklane pole; nagłówki albumu/playlisty/wykonawcy z etykietą typu i cieniem w kolorze akcentu.
- [F] Ikona aplikacji **bez zmian** — jej opis w kodzie mówi, że ma proporcje jak ikona wersji na PC.
- [T] `testDebugUnitTest` 10/10, `lintDebug` 0 błędów (21 ostrzeżeń), wersja release zbudowana `build.bat`.
- [T] **Zainstalowane na telefonie** (aktualizacja) i sprawdzone: Główna, playlista, start i pauza odtwarzania (także klawiszem multimediów przez MediaSession), mini odtwarzacz, pełny odtwarzacz, kolejka, Biblioteka, Szukaj.
- [P] Raz podczas testu odtwarzanie wznowiło się samo po pauzie; nie dało się tego powtórzyć tą samą sekwencją w interfejsie — możliwe, że wznowił je system lub słuchawki Bluetooth.

### Poprawki po uwagach (2026-11-26)

- [F] Dolna nawigacja minimalistyczna: same ikony bez paska i obramowań, aktywna jasna z kropką w kolorze akcentu (nazwy dla czytnika ekranu zostają).
- [F] Przyciski i chipy bez białych półprzezroczystych obramowań — ciemne wypełnienie (`Chip`), przyciski w górnej części odtwarzacza i strzałka wstecz jako same ikony.
- [F] Pasek stanu (bateria, Bluetooth) przezroczysty — usunięte zaciemnienie nad treścią.
- [F] **Tekst zsynchronizowany z muzyką (karaoke)**: nowy `net/SyncedLyrics.kt` pobiera tekst w formacie LRC z publicznej bazy LRCLIB (lrclib.net, bez klucza); śpiewana linia jest jasna i powiększona, lista sama przewija się do niej, dotknięcie linii przewija utwór, ręczne przewinięcie wstrzymuje automat na 4 s. Pozycja odtwarzania (aktualizowana co 0,5 s) jest dopełniana zegarem klatek. Gdy LRCLIB nie ma utworu w tej samej długości (±4 s), zostaje zwykły tekst z YouTube Music. **Do lrclib.net trafiają tytuł, wykonawca i długość utworu.**
- [F] Panel „Następne / Tekst" przebudowany: rozmyta okładka w tle, bieżący utwór z przyciskiem pauzy, zakładki jako tekst z podkreśleniem, łagodne wygaszanie linii tekstu przy krawędziach.
- [T] `LyricsTest` 5/5 (format LRC, wybór wersji, aktywna linia, odpowiedź LRCLIB, czyszczenie tytułu) — razem 15/15; lint 0 błędów; zainstalowane na telefonie i sprawdzone na „Małomiasteczkowy" (Dawid Podsiadło): linie podświetlają się w rytm utworu, kolejka i przełączanie zakładek działają.

### Nowy język przycisków (2026-11-26)

- [F] Zamiast kapsuł („pigułek") i okrągłych szklanych przycisków: **główna akcja** to koło w kolorze akcentu z ikoną (spójne z przyciskiem odtwarzania w odtwarzaczu) — na stronie albumu/playlisty duże koło „Odtwórz" w środku rzędu; **akcje drugorzędne** to sama ikona z podpisem pod spodem (Pobierz, Losowo, Udostępnij, Następne, Tekst, Oznaczaj); **chipy i filtry** (Główna, wyniki wyszukiwania) to tekstowe zakładki podkreślane akcentem; **linki** („Więcej", „Pokaż wszystkie") to tekst w kolorze akcentu ze strzałką.
- [F] Filtr nastrojów: buźki z licznikiem i kreską w kolorze nastroju zamiast chipów. Biblioteka: lista wierszy (ikona, tytuł szeryfem, strzałka) zamiast kafli. Wyloguj, Pomiń, Zakończ, Anuluj — przyciski tekstowe.
- [T] Testy 15/15, lint 0 błędów (20 ostrzeżeń), release zbudowany i zainstalowany.

### Szkło z okładki, wyrównanie, liczniki nastrojów (2026-11-26)

- [F] Pasek wyszukiwania i mini odtwarzacz nad nawigacją mają tło „szkło z okładki" (`ArtGlass`): rozmyta okładka grającego utworu, przyciemnienie w kolorze akcentu, połysk u góry; zmienia się płynnie z utworem. Bez grającego utworu zostaje sam odcień akcentu.
- [F] Pobierz i Losowo na stronie albumu/playlisty: środek ikony na wysokości środka koła „Odtwórz", podpis pod spodem (`SideAction`).
- [F] **Błąd:** liczniki nastrojów (Neutralne/Smutne/Wesołe/Bez) liczyły też sekcję „Sugerowane" pod playlistą (np. „Bez 15" przy playliście z 9 utworami). Teraz liczą tylko wpisy playlisty (`PageState.ownSongs()` — wpisy mają `setVideoId`, sugestie nie). To samo dotyczy odtwarzania z filtrem nastrojów, szybkiego oznaczania i pobierania całej playlisty; przy włączonym filtrze sugestie są ukryte.
- [T] Testy 15/15; na telefonie sprawdzone: wyrównanie przycisków, liczniki na playliście „Aha p" (8 z 9 utworów, sugestie nieliczone), pasek wyszukiwania. Mini odtwarzacza ze szkłem z okładki nie sprawdziłem na ekranie — w tym czasie grała muzyka w innej aplikacji i nie chciałem jej przerywać.

### Best, playlisty na Głównej, mini odtwarzacz, pasek postępu (2026-11-26)

- [F] Nowa kategoria **„Best"** (najlepsze utwory, różowa gwiazdka) obok Neutralne/Smutne/Wesołe — w menu utworu, w odtwarzaczu, w szybkim oznaczaniu i w filtrze na stronie playlisty (zamiast filtra „Bez"). Zapisuje się jak nastroje: czwarta prywatna playlista „Nastrój: Best" na koncie, synchronizowana tym samym mechanizmem. Utwór ma jedną kategorię (Best albo nastrój). [P] Wersja na PC zna tylko trzy pierwsze playlisty — utwory z „Best" zobaczy jako bez nastroju; nie sprawdzałem jej kodu.
- [F] Jednorazowa migracja zapisanych filtrów: stary bit „bez nastroju" jest usuwany, żeby filtr nie zaczął nagle pokazywać samych „Best".
- [F] Główna: na samej górze „Twoje playlisty" (karta „Polubione" + playlisty z Biblioteki), propozycje YouTube („Szybki wybór" itd.) niżej.
- [F] Mini odtwarzacz: przezroczyste szkło w barwach okładki (odcień akcentu + połysk), bez rozmytej okładki i cienia — tło aplikacji prześwituje.
- [F] Pasek postępu w odtwarzaczu bez poświaty.
- [T] Testy 15/15, lint 0 błędów; na telefonie sprawdzone: Główna z playlistami u góry, rząd nastrojów z „Best", mini odtwarzacz, pasek postępu.

### Mini odtwarzacz nad listą (2026-11-26)

- [F] Mini odtwarzacz unosi się nad treścią: lista przewija się pod nim i jest widoczna wokół niego, a sama kapsuła jest nieprzezroczysta (ciemne tło + odcień w kolorze okładki, połysk, lekki cień). Listy mają na końcu dodatkowe miejsce (`bottomPad()`), żeby ostatni utwór nie chował się pod odtwarzaczem. Próba matowego szkła z rozmyciem treści pod spodem została wycofana na prośbę o nieprzezroczystą kapsułę.
- [T] Lint 0 błędów, testy 15/15; na telefonie sprawdzone przewijanie długiej playlisty pod odtwarzaczem.

### Głębia mini odtwarzacza, jeden motyw kolorystyczny (2026-11-26)

- [F] Mini odtwarzacz z głębią: światło z góry (jaśniej u góry, ciemniej u dołu), cienka jasna krawędź u góry, delikatna faktura rozmytej okładki, cień w kolorze okładki, wypukły przycisk odtwarzania (jaśniejszy środek, kolorowy cień), cień pod wirującą okładką.
- [F] Tło stron (playlista, album) przy grającym utworze bierze motyw z okładki piosenki, tak jak akcent — wcześniej tło szło z okładki playlisty, a przyciski z okładki piosenki i kolory się gryzły. Bez grającego utworu tło dalej bierze okładkę strony.
- [T] Lint 0 błędów, testy 15/15; na telefonie: playlista „Nastrój: Neutralne" przy granym „Landline" ma tło i akcenty w jednej barwie, kapsuła ma wyraźną głębię.

### Kolor mini odtwarzacza, „Best" jako osobna kategoria, wspólne z PC (2026-11-27)

- [F] **Skąd był biały nalot na mini odtwarzaczu:** pionowy gradient „światła z góry" i linia na górnej krawędzi były białe. Przy jasnych okładkach dawało to szarobiały odcień niepasujący do piosenki. Teraz: akcent z okładki przyciemniony do nasyconego odcienia (`lerp(akcent, czerń, 0.55)`) jako tło, cień w tym samym odcieniu, światło z góry i linia na krawędzi w kolorze akcentu.
- [F] **„Best" niezależnie od nastroju** (zastępuje wczorajszy model „Best zamiast nastroju"): utwór może być np. wesoły i Best. `Moods.kt` ma dwie niezależne grupy `CategorySync`: nastroje (3 playlisty, utwór w najwyżej jednej) i Best (playlista „Nastrój: Best"). Każda ma własną kolejkę, stan bazowy i scalanie; synchronizacja czyta bibliotekę raz. Filtr łączy wybory przez „lub" (`matchMask`).
- [F] Migracja `best2`: wpisy z wartością 3 (wczorajszy Best jako nastrój) przechodzą do grupy Best.
- [F] Interfejs: w menu utworu 3 nastroje i osobno „Dodaj do Best" / „Best ✓ (usuń)"; gwiazdka obok buźki w wierszach i w kolejce; w odtwarzaczu przycisk-gwiazdka obok nastroju; w szybkim oznaczaniu kafelek „+ Best" / „Best ✓", który nie przechodzi do następnego utworu; w filtrze Best liczony osobno.
- [F] **Wspólne z PC:** wersja na komputer ma teraz ten sam model, te same 4 playlisty i to samo scalanie. Poprzednia uwaga „wersja na PC zna tylko trzy pierwsze playlisty" jest nieaktualna.
- [T] Testy jednostkowe 16/16 (nowy test `bestIsIndependentOfMood`), lint 0 błędów, `build.bat` OK, APK zainstalowany na telefonie (A069, 2026-11-27 00:53).
- [P] Na telefonie nie sprawdzałem wyglądu po instalacji: w chwili instalacji był na nim otwarty TikTok, więc nie przejmowałem ekranu. Do sprawdzenia: kolor mini odtwarzacza, gwiazdka Best w menu, w odtwarzaczu i w filtrze.

### Usuwanie z playlisty, dotknięcie bieżącego utworu (2026-11-28)

- [F] **„Usuń z playlisty"** w menu utworu, tylko we własnych playlistach (nagłówek `musicEditablePlaylistDetailHeaderRenderer`; sprawdzone na prawdziwych odpowiedziach: własna go ma, playlista z list przebojów nie). Utwór znika od razu, na dole pasek „Usunięto: … · Cofnij". Na konto usunięcie trafia po 5 s (`PlaylistEdit.kt`). Gdy się nie uda, utwór wraca i pojawia się komunikat. W playlistach „Nastrój: …" usunięcie idzie przez `Moods`.
- [F] Dotknięcie bieżącego utworu na liście pauzuje lub wznawia. Wcześniej zaczynało go od początku.
- [T] Testy jednostkowe **18/18** (nowy `ParserTest`: własna / cudza playlista), lint 0 błędów, APK zainstalowany (2026-11-28 21:34).
- [P] Wyglądu na telefonie nie sprawdzałem. Najpierw ekran był zablokowany, potem był na nim otwarty TikTok, więc nie przejmowałem ekranu. Przegląd „niedociągnięć" zrobiłem w tej rundzie na zrzutach wersji na PC. Telefon ma już korektor w wierszu bieżącego utworu, więc błąd z ikoną pauzy go nie dotyczył.
