# Smart Search

**Smart Search** är en webbaserad applikation där användare kan ladda upp en bild och få hjälp att hitta platsen där bilden togs.

Systemet använder bildens EXIF-metadata för att läsa GPS-information och hämta bildens geografiska koordinater. Om GPS-information finns visas platsen automatiskt med markör, latitud och longitud på en interaktiv karta (OpenStreetMap). Om bilden saknar GPS-information analyserar **Smart Search (Google Gemini API)** bilden automatiskt för att identifiera platsen, och om platsen inte kan avgöras automatiskt får användaren ett meddelande och kan själv klicka på kartan eller ange koordinaterna manuellt.

Användaren kan även se teknisk information om bilden och den hittade platsen. Bilderna lagras i Garage via dess S3-kompatibla API och information om bilder och koordinater hanteras i applikationen.

---

## Funktioner

* **Ladda upp bilder** (JPEG, PNG, GIF, BMP – max 10 MB) till S3-kompatibel lagring (Garage).
* **Läsa EXIF-metadata från bilder** (kamera, kameramodell, datum, ISO m.m.).
* **Hämta GPS-koordinater automatiskt** om de finns inbäddade i bilden.
* **Visa bildens plats på kartan** via **OpenStreetMap & Leaflet.js** med markör, latitud, longitud samt direktlänk till fullskärmskarta.
* **Smart Search (Google Gemini API)** – analyserar bilden med AI för att hitta platsnamn och GPS-koordinater när EXIF-metadata saknas, samt låter användaren klicka direkt på kartan (eller dra markören) för att välja eller justera platsen manuellt.
* **Visa information om uppladdade bilder.**
* **Spara och hantera bilder och deras platsinformation.**

---

## Tekniker och verktyg

* **Java 21 & Spring Boot 4.2.x** – backend, REST/MVC-controllers och affärslogik.
* **Thymeleaf, HTML/CSS & JavaScript** – server-side webbgränssnitt samt interaktiv klientlogik i webbläsaren.
* **PostgreSQL (PostGIS dependency)** – databasstöd för geografisk data.
* **S3-kompatibel objektlagring (Garage)** – säker lagring och hämtning av uppladdade bilder.
* **Metadata Extractor (`com.drewnoakes`)** – avläsning av bildmetadata och EXIF GPS-koordinater.
* **OpenStreetMap & Leaflet.js** – interaktiv karta och geografisk positionering utan krav på extern kart-API-nyckel.
* **Google Gemini API (Spring AI)** – bildanalys och platsidentifiering när GPS-metadata saknas.
* **Docker och Docker Compose** – containerisering och driftsättning.
* **Git och GitHub** – versionshantering och samarbete.

---

## Bildlagring med S3 Garage

Som standard laddas bilder upp direkt till Garage via dess S3-kompatibla API. Ange S3-nycklarna som miljövariablerna `AWS_ACCESS_KEY_ID` och `AWS_SECRET_ACCESS_KEY` (antingen i en lokal `.env`-fil eller i terminalen). Endpoint, region och bucket är `https://fungover.org`, `garage` och `a045f2`, och anges direkt i `application.properties`. Uppladdningen misslyckas tydligt om nycklar saknas; appen växlar inte tyst till lokal lagring. **S3-nycklarna får aldrig checkas in i Git.**

I PowerShell startar du appen så här efter att du fått nycklarna:

```powershell
\$env:AWS_ACCESS_KEY_ID = "<access-key>"
\$env:AWS_SECRET_ACCESS_KEY = "<secret-key>"
.\mvnw.cmd spring-boot:run
```

Lokal fillagring kan väljas uttryckligen för utvecklingstester med `SMARTSEARCH_UPLOAD_STORAGE=local`.

---

## Databas: PostgreSQL med PostGIS

Varje sökt bild sparas i tabellen `searched_images`: filnamn, bild-URL, EXIF-metadata (`jsonb`), källa (`EXIF`, `AI`, `MANUAL` eller `MISSING`), platsnamn och motivering från Gemini AI, latitud/longitud samt platsen som PostGIS-geometri `geometry(Point, 4326)`. När användaren justerar platsen manuellt uppdateras raden.

Starta databasen med Docker Compose:

```powershell
docker compose up -d postgres
```

Standardanslutningen är `jdbc:postgresql://localhost:5432/smartsearch` med användare/lösenord `smartsearch`. Den kan ändras med miljövariablerna `SMARTSEARCH_DB_URL`, `SMARTSEARCH_DB_USERNAME` och `SMARTSEARCH_DB_PASSWORD`. PostGIS-tillägget aktiveras automatiskt (`schema.sql`) och tabellen skapas av Hibernate vid start.

**Alla sökta bilder på kartan (`GET /map/all`):** Visar alla sparade bilder med plats som markörer på kartan (färg efter källa). Klicka på en markör för att se bilden, platsnamn, koordinater och EXIF-information. Datan hämtas från `GET /map/api/photos`.

---

## Visa bildens plats på kartan (OpenStreetMap & Leaflet.js)

När en bild laddas upp kontrollerar applikationen om bildens EXIF-metadata innehåller `GPS-koordinater` och skickar användaren vidare till kartvyn (`GET /map`):

* **Endpoint i `application.properties`:** `map.openstreetmap.endpoint=https://openstreetmap.org`
* **Kartvy (`GET /map`):** Visar den uppladdade bilden (hämtad säkert via backend-endpointen `GET /map/image/{filename}`), bildens EXIF-metadata samt en interaktiv **OpenStreetMap**-karta:
   * **Om GPS-metadata finns:** Kartan zoomar in automatiskt på platsen, sätter ut en markör och visar bildens **latitud** och **longitud** med statusen *"Plats hämtad från bildens EXIF-metadata"*.
   * **Om GPS-metadata saknas:** Applikationen går vidare till AI-platsanalys, och användaren kan även klicka direkt på kartan eller dra markören för att välja position.

---

## Smart Search med AI (Google Gemini API)

Om en uppladdad bild saknar GPS-koordinater i sin EXIF-metadata (t.ex. en skärmdump, en bild nedladdad från webben eller en bild skickad via mejl/chatt) aktiveras AI-platsanalysen automatiskt i bakgrunden:

1. **Konfiguration i `.env`:**
   Lägg in din Google AI Studio-nyckel i din lokala `.env`-fil (nyckeln checkas inte in i Git):
   ```properties
   GEMINI_API_KEY=<din-gemini-api-nyckel>
   ```
   *(Applikationen använder Spring AI med modellen `gemini-3.5-flash-lite` som är konfigurerad i `application.properties`).*
2. **Automatiskt flöde (`SmartSearchService`):**
   * Hämtar den sparade bildfilen säkert från S3 (`ImageStorageService`).
   * Skickar bilden till **Google Gemini API** för visuell analys av motivet.
   * Returnerar **platsnamn**, **latitud**, **longitud** samt en kort **motivering** på svenska.
3. **När AI lyckas vs. misslyckas (Viktigt att känna till):**
   * **När AI lyckas:** AI:n läser inte dolda textfiler utan analyserar själva motivet. Den lyckas när bilden innehåller **kända landmärken** (t.ex. *Västerås slott*) eller **små visuella ledtrådar** som en **busskur med hållplatsnamn**, en **gatuskylt i hörnet**, en **lokal pizzeria/butik bredvid**, eller en **skylt med postnummer/stadsdel**.
   * **När AI misslyckas:** Om bilden saknar sådana geografiska ledtrådar (t.ex. en närbild på en fågel, en fotbollsmålvakt eller ett föremål utan tydlig bakgrund) svarar AI:n ärligt att platsen inte kan avgöras automatiskt istället för att gissa fel.
4. **Interaktiv markör och manuell justering (`POST /map/update`):**
   * När GPS-metadata saknas i bilden kan användaren **klicka direkt var som helst på kartan** (eller **dra markören**) så fylls latitud och longitud i automatiskt.
   * Användaren kan även skriva in koordinater för hand och klicka på **Spara och uppdatera karta**.

---

## Så testar du applikationen

### Del 1: Test med äkta EXIF GPS-koordinater
1. Slå på **Platstjänster (GPS)** för kamera-appen i din mobiltelefon och ta ett foto.
2. Anslut mobilen till datorn med **USB-kabel** (välj **Filöverföring**) och kopiera originalbilden från `DCIM/Camera` till datorn *(e-post, WhatsApp och Messenger rensar ofta bort GPS-data)*.
3. Starta applikationen, öppna **`http://localhost:8080`** och ladda upp bilden.
4. Du skickas automatiskt till **`http://localhost:8080/map`** där etiketten **"✓ Plats hämtad från bildens EXIF-metadata"**, **Latitud**, **Longitud** och en **markör på rätt plats** visas.

### Del 2: Test av AI-sökning, klickbar karta och manuell justering
1. **Testfall 1 – Bild med tydliga ledtrådar (AI identifierar platsen):**
   * Ladda ner en vanlig **`.jpg`**- eller **`.png`**-bild (max **10 MB**) från t.ex. Google Bilder (eller ta en skärmdump med `Win + Shift + S`) som visar en känd byggnad eller tydliga ledtrådar (t.ex. *Västerås slott*, en busshållplats med namnskylt eller en gatuskylt).
   * Ladda upp bilden på **`http://localhost:8080`**.
   * Verifiera på **`/map`** att etiketten **"✨ Plats identifierad med Google Gemini AI"**, platsnamn, AI-motivering, koordinater och markör visas på kartan.
2. **Testfall 2 – Bild utan ledtrådar + klicka på kartan för att välja plats:**
   * Ladda upp en `.jpg`- eller `.png`-bild (max **10 MB**) som saknar geografiska ledtrådar (t.ex. en närbild på ett djur, en idrottare eller ett föremål).
   * Verifiera på **`/map`** att varningen **"⚠ Plats kunde inte avgöras automatiskt"** samt AI:ns förklaring visas.
   * **Klicka direkt var som helst på kartan** (eller **dra markören**) och se hur latitud och longitud fylls i automatiskt, klicka sedan på **Spara och uppdatera karta** för att spara platsen.
  
---

## Köra med Docker

Projektet kan byggas som en Docker-image och köras tillsammans med databasen via Docker Compose.

| Fil | Innehåll |
|---|---|
| `Dockerfile` | Bygger appen med Maven (Java 21) och kör den i en liten Java 21-image som en vanlig användare (inte root) |
| `.dockerignore` | Håller `.env`, `target/`, `uploads/` och `.idea/` utanför imagen |
| `compose.yaml` | Tjänsterna `postgres` (PostgreSQL med PostGIS, port 5432) och `app` (Smart Search, port 8080) |

### Förutsättningar

* [Docker Desktop](https://www.docker.com/products/docker-desktop/) är installerat och igång.
* En `.env`-fil i projektets rotmapp med nycklarna:

```properties
GEMINI_API_KEY=din-gemini-nyckel
AWS_ACCESS_KEY_ID=din-s3-access-key
AWS_SECRET_ACCESS_KEY=din-s3-secret-key
```

### Bygg och starta allt

Kör från projektets rotmapp (där `compose.yaml` ligger):

```powershell
docker compose up -d --build
```

Öppna sedan [http://localhost:8080](http://localhost:8080). Första bygget tar några minuter eftersom Maven laddar ner beroenden; senare byggen går snabbare. Appen startar först när databasen är redo.

I Docker ansluter appen till databasen via tjänstens namn (`jdbc:postgresql://postgres:5432/smartsearch`) i stället för `localhost`.

### Starta bara databasen (och kör appen från IntelliJ eller Maven)

```powershell
docker compose up -d postgres
.\mvnw.cmd spring-boot:run
```

Om både Docker-appen och den lokala appen körs samtidigt krockar de om port 8080. Stoppa då Docker-appen först med `docker compose stop app`.

### Vanliga kommandon

| Vad | Kommando |
|---|---|
| Bygg om och starta efter kodändringar | `docker compose up -d --build` |
| Bygg bara imagen (`smartsearch:latest`) | `docker compose build app` |
| Visa status | `docker compose ps` |
| Följ appens loggar | `docker compose logs -f app` |
| Följ databasens loggar | `docker compose logs -f postgres` |
| Stoppa allt (data sparas) | `docker compose down` |
| Stoppa och radera all data | `docker compose down -v` |
| Öppna SQL-prompt mot databasen | `docker compose exec postgres psql -U smartsearch -d smartsearch` |

### Data och volymer

* `postgres-data` – databasen (sökta bilder, EXIF-metadata och platser). Finns kvar efter `docker compose down`.
* `uploads-data` – bilder som sparas lokalt när `SMARTSEARCH_UPLOAD_STORAGE=local`. Med standardinställningen (`s3`) sparas bilderna och deras metadata-JSON i S3 Garage.

`docker compose down -v` raderar båda volymerna.

### API-nycklar

`.env` kopieras **aldrig** in i imagen (den står i `.dockerignore`) och checkas inte in i Git (den står i `.gitignore`). Compose skickar nycklarna till containern som miljövariabler först när den startar, så imagen kan pushas till ett register utan att nycklarna följer med. Lägg aldrig till `COPY .env` i `Dockerfile`.

### Felsökning

* **`no such service: postgres`** – terminalen står i fel mapp, eller `compose.yaml` är inte sparad. Kör `docker compose config --services`; den ska visa `postgres` och `app`.
* **`ERR_CONNECTION_RESET` vid uppladdning** – bilden är större än 10 MB.
* **Appen startar inte** – kontrollera att `.env` finns och innehåller `GEMINI_API_KEY`, och läs felet med `docker compose logs app`.
* **Port 5432 eller 8080 är upptagen** – en annan PostgreSQL eller app körs redan på datorn. Stoppa den, eller ändra porten till vänster i `ports` i `compose.yaml` (t.ex. `'8081:8080'`).

---
