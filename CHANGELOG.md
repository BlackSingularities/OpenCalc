# Historia zmian

## 1.3.0

- Klawisz ⌫ jest teraz w głównej siatce, obok „0” i przecinka; „±” przeniesiony do paska pamięci.
- Koniec z zawieszaniem: bardzo duże nPr, nCr, mod i głęboko zagnieżdżone nawiasy nie blokują aplikacji ani jej ponownego uruchomienia, a podgląd liczy się w tle.
- Poprawne wyniki: kwadrat i potęga ujemnego wyniku (−5, x² = 25), lcm dużych liczb, asinh, sec i csc, równania sześcienne i macierze o małych współczynnikach.
- Całka rozbieżna jest tak opisana, zamiast pokazywać przypadkową liczbę, a ułamek będący przybliżeniem ma znak ≈.
- Działają zapisy 7 mod π i 2|3| oraz przecinek dziesiętny na wykresach i w analizie funkcji (0,5x).
- Klawisze mod i ° po „=” liczą dalej od wyniku, „±” działa na nawiasach i funkcjach, a kwota słownie poprawnie zaokrągla grosze.
- Przypięte obliczenia nie znikają z historii po 300 wpisach.
- Prywatność: historia nie trafia do kopii w chmurze, a zgłoszenie bez zgody na dane techniczne nie zawiera wersji ani języka.
- Aktualizacje: kontrola pobranego pliku i pytanie o zgodę na powiadomienia (Android 13+).

## 1.2.3

- Obok „Postaw kawę” jest teraz także link PayPal do wsparcia rozwoju.

## 1.2.2

- Ikona aplikacji bez tła: na ekranie głównym widać sam kolorowy emblemat, spójnie z trybem „Bez tła” w OpenDesktop.

## 1.2.1

- Poprawka budowania: wersja 1.2.0 nie powstała (błąd kompilacji w CI) – jej zmiany wchodzą w tę wersję.
- Zgłaszanie błędów i sugestii: nowa pozycja „Zgłoś błąd lub sugestię” – opis trafia prosto do autora przez redzikowski.com, e-mail jest opcjonalny.
- Po nieoczekiwanym zamknięciu aplikacja przy następnym uruchomieniu proponuje wysłanie raportu o błędzie – tylko za zgodą użytkownika.

## 1.2.0

- Dokładna arytmetyka dziesiętna: 0,1 + 0,2 = 0,3, kwoty i duże silnie liczone dokładnie (na ekranie do 15 cyfr znaczących).
- Liczby zespolone: jednostka i, wyniki w postaci a + bi, funkcje re, im, arg, conj, a √ i ln liczb ujemnych w działaniach z i.
- Wersja angielska i wybór języka (domyślnie język systemu); kolejne języki dodaje się jednym plikiem słownika.
- Jasny motyw (do wyboru: jak w systemie, ciemny, jasny).
- Przelicznik walut z kursami średnimi NBP, działający też bez internetu na ostatnio pobranej tabeli.
- Wykresy: krzywe parametryczne, wykresy biegunowe, nierówności (zamalowany obszar) i tabela wartości.
- Widżet kalkulatora na ekran główny.
- Dostępność: opisy klawiszy dla TalkBack, ogłaszanie wyniku, lepszy kontrast drobnych napisów.
- Tablety i duże ekrany: osobny układ kalkulatora w poziomie, boczny pasek zakładek na szerokich oknach, ograniczona szerokość treści w pionie.

## 1.1.2

- Bez żadnych wzmianek o GitHubie w aplikacji: nowy adres serwera aktualizacji, komunikaty błędów bez nazw zewnętrznych serwerów.

## 1.1.1

- Komunikat o nowej wersji bez listy zmian, linków i informacji, skąd pobierana jest aktualizacja.

## 1.1.0
- Nowy tryb klawiszy naukowych: przesuwane klawisze wielofunkcyjne – dotknięcie wpisuje funkcję główną, przesunięcie w górę lub w dół funkcję z małego podpisu. Do wyboru w ustawieniach obok dotychczasowego panelu.
- Zaokrąglenie przycisków ustawiane suwakiem, domyślnie prawie kwadratowe.
- Dolny pasek: wybrana zakładka to biały kafel z czarną ikoną i podpisem.
- Ładniejsze karty narzędzi: tytuł u góry, ikona w prawym górnym rogu.
- Liczba słownie zawsze jako kwota w złotych, z groszami słownie.

## 1.0.3

- Nowa profesjonalna ikona aplikacji i dopasowane kolorystycznie jasne tło.
- Spójne ikony adaptacyjne, monochromatyczne i ekran uruchamiania.

## 1.0.2
- Kalkulator mieści się na każdym ekranie: wysokość klawiszy i wyświetlacza liczy się z tego, co faktycznie zostaje po paskach narzędzi, więc przy rozwiniętych funkcjach naukowych nadal widać wyrażenie i cały wynik.
- Rozmiar wyniku, podglądu i opisów skaluje się razem z wysokością wyświetlacza; podpisy klawiszy dopasowują się do ich wysokości.
- Na wąskich telefonach pasek narzędzi używa mniejszych ikon, więc nic nie wypada za krawędź.
- Na bardzo niskich ekranach całość da się przewinąć, zamiast ucinać górę.

## 1.0.1
- Dolny pasek zakładek bez tła i obramowania, przy samej krawędzi ekranu; wybraną zakładkę znaczy biały podpis z kropką.
- Pole wyniku nie obcina już cyfr u góry: wiersz jest wyższy od znaków, a liczba trzyma się dolnej krawędzi zamiast uciekać pod pasek stanu.
- Rozmiar wyniku dobiera się płynniej do długości, klawisze są nieco większe na wysokich ekranach.

## 1.0.0
- Kalkulator naukowy: funkcje trygonometryczne, hiperboliczne, logarytmy, potęgi i pierwiastki, silnia, kombinatoryka, NWD i NWW, tryby DEG/RAD/GRAD.
- Edycja z kursorem, podgląd wyniku na żywo, mnożenie domyślne (2π, 3(x+1)), procenty jak w kalkulatorach biurowych.
- Wynik w wielu zapisach: ułamek, liczba mieszana, naukowy, inżynierski, HEX/BIN/OCT, stopnie-minuty-sekundy.
- Historia z przypinaniem, pamięć M, zmienne A–F, Ans, lista funkcji z wyszukiwarką.
- Wykresy do 8 funkcji: przesuwanie, powiększanie palcami, odczyt wartości, pochodna, miejsca zerowe, ekstrema i przecięcia.
- Przeliczniki jednostek: 17 kategorii, wszystkie jednostki naraz.
- 16 narzędzi: równania i układy, analiza funkcji (pochodna, całka), statystyka i regresja, macierze, systemy liczbowe, ułamki, teoria liczb, procenty, VAT, kredyt, lokata z podatkiem Belki, daty, koszt podróży, napiwek, BMI, kwota słownie.
- Aktualizacje w aplikacji przez redzikowski.com.
