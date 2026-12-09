# Smart Search

**Smart Search** är en webbaserad applikation där användare kan ladda upp en bild och få hjälp att hitta platsen där bilden togs.

Systemet använder bildens EXIF-metadata för att läsa GPS-information och hämta bildens geografiska koordinater. Om GPS-information finns visas platsen automatiskt med markör, latitud och longitud på en interaktiv karta (OpenStreetMap). Om bilden saknar GPS-information får användaren ett tydligt meddelande om att GPS-metadata saknas.

Användaren kan även se teknisk information om bilden och den hittade platsen. Bilderna lagras i Garage via dess S3-kompatibla API och information om bilder och koordinater hanteras i applikationen.

---

## Funktioner

* **Ladda upp bilder** (JPEG, PNG, GIF, BMP – max 10 MB) till S3-kompatibel lagring (Garage).
* **Läsa EXIF-metadata från bilder** (kamera, kameramodell, datum, ISO m.m.).
* **Hämta GPS-koordinater automatiskt** om de finns inbäddade i bilden.
* **Visa bildens plats på kartan** via **OpenStreetMap** med markör, latitud, longitud samt direktlänk till fullskärmskarta.
* **Smart Search (Google Gemini API)** – försöka hitta var en bild togs med hjälp av AI om GPS-metadata saknas *(under utveckling)*.
* **Visa information om uppladdade bilder.**
* **Spara och hantera bilder och deras platsinformation.**

---

## Tekniker och verktyg

* **Java 21 & Spring Boot 4.2.x** – backend, REST/MVC-controllers och affärslogik.
* **Thymeleaf** – server-side webbgränssnitt.
* **PostgreSQL (PostGIS dependency)** – databasstöd för geografisk data.
* **S3-kompatibel objektlagring (Garage)** – säker lagring och hämtning av uppladdade bilder.
* **Metadata Extractor (`com.drewnoakes`)** – avläsning av bildmetadata och EXIF GPS-koordinater.
* **OpenStreetMap** – inbäddad interaktiv karta och geografisk positionering utan krav på API-nyckel.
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

## Visa bildens plats på kartan (OpenStreetMap)

När en bild laddas upp kontrollerar applikationen om bildens EXIF-metadata innehåller `GPS-koordinater`:

* **Endpoint i `application.properties`:** `map.openstreetmap.endpoint=https://openstreetmap.org`
* **Startvy (`GET /`):** Laddar upp bilden till S3, läser ut EXIF-metadata och visar knappen **"Visa bildens plats på Google Maps →"** (som leder vidare till kartvyn).
* **Kartvy (`GET /map`):** Visar den uppladdade bilden (hämtad säkert via backend-endpointen `GET /map/image/{filename}`) tillsammans med en inbäddad **OpenStreetMap**-karta:
    * **Om GPS-metadata finns:** Kartan zoomar in automatiskt på platsen, sätter ut en markör och visar bildens **latitud** och **longitud** med statusen *"Plats hämtad från bildens EXIF-metadata"*.
    * **Om GPS-metadata saknas:** Visas statusen *"GPS-metadata saknas i bilden"*.

---

## Så testar du funktionen (Viktigt om GPS-metadata i bilder)

För att testa att kartan automatiskt läser ut GPS-koordinater och placerar ut markören behöver bilden du laddar upp ha kvar sina ursprungliga EXIF GPS-taggar.

### 1. Skaffa en testbild med äkta GPS-koordinater (Rekommenderat sätt)
1. Slå på **Platstjänster (GPS)** för kamera-appen i din mobiltelefon.
2. Ta ett foto utomhus (eller på en valfri plats).
3. Anslut mobilen till datorn med **USB-kabel** och välj **Filöverföring** på mobilen.
4. Kopiera originalbilden direkt från mobilens mapp `DCIM/Camera` till en valfri mapp på datorn.

> **Varför USB-kabel (eller Google Drive/OneDrive i originalkvalitet)?**
> Om du skickar en bild direkt via **e-post (t.ex. Gmail)**, **WhatsApp**, **Messenger** eller laddar ner bilder från **internet/sociala medier**, rensas GPS-koordinaterna nästan alltid bort automatiskt av integritetsskäl (även om kameramodell och datum ibland finns kvar). Då kommer appen att visa *"GPS-metadata saknas i bilden"*.

### 2. Teststeg i webbläsaren
1. Starta applikationen och öppna **`http://localhost:8080`**.
2. Klicka på **Choose File** och välj din originalbild från datorn, klicka sedan på **Ladda upp**.
3. Kontrollera under **EXIF-metadata** att raden **`GPS-koordinater`** visas med latitud och longitud.
4. Klicka på den gröna knappen **Visa bildens plats på Google Maps →** (öppnar **`http://localhost:8080/map`**).
5. Verifiera att:
    * Din uppladdade bild visas till vänster.
    * Etiketten **"Plats hämtad från bildens EXIF-metadata"** samt **Latitud** och **Longitud** visas under bilden.
    * OpenStreetMap-kartan till höger visar en **blå markör på exakt rätt plats**.
