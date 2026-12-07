# Smart Search

Smart Search är en webbaserad applikation där användare kan ladda upp en bild och få hjälp att hitta platsen där bilden togs.

Systemet använder bildens EXIF-metadata för att läsa GPS-information och hämta bildens geografiska koordinater. Om GPS-information finns visas platsen automatiskt på Google Maps. Om bilden saknar GPS-information får användaren ett meddelande och kan själv välja en plats på kartan.

Användaren kan även se information om bilden och den hittade platsen. Bilderna lagras i Garage via dess S3-kompatibla API och information om bilder och koordinater sparas i databasen.

## Funktioner

* Ladda upp bilder.
* Smart Search (Google Lens) – försöka hitta var en bild togs med hjälp av AI on metadata saknar.
* Läsa EXIF-metadata från bilder.
* Hämta GPS-koordinater automatiskt om de finns.
* Visa bildens plats på Google Maps.
* Visa information om uppladdade bilder.
* Spara och hantera bilder och deras platsinformation.

## Tekniker och verktyg

* **Java** – programmeringsspråk.
* **Spring Boot** – backend och API.
* **Thymeleaf** – webbgränssnitt.
* **PostgreSQL (PostGIS dependency)** – databas för bilder och GPS-koordinater.
* **S3-kompatibel objektlagring (Garage)** – lagring av uppladdade bilder.
* **Metadata API** – läsa bildmetadata och GPS-koordinater.
* **Google Maps API** – visa kartor och geografiska positioner.
* **Docker och Docker Compose** – köra applikationen och dess tjänster i containrar.
* **GitHub Actions** – automatiserad testning och byggprocess (CI/CD).
* **Git och GitHub** – versionshantering och samarbete.

## Bildlagring med S3 Garage

Som standard laddas bilder upp direkt till Garage via dess S3-kompatibla API. Ange S3-nycklarna som
miljövariablerna `AWS_ACCESS_KEY_ID` och `AWS_SECRET_ACCESS_KEY`. Standardvärdena för endpoint, region och bucket är
`https://s3.fungover.org`, `garage` och `a045f2`. De kan ändras med `S3_ENDPOINT`, `S3_REGION`
och `S3_BUCKET_NAME`. Uppladdningen misslyckas tydligt om nycklar saknas; appen växlar inte tyst till lokal lagring.
S3-nycklarna ska inte checkas in i Git.

I PowerShell startar du appen så här efter att du fått nycklarna:

```powershell
$env:AWS_ACCESS_KEY_ID = "<access-key>"
$env:AWS_SECRET_ACCESS_KEY = "<secret-key>"
.\mvnw.cmd spring-boot:run
```

Lokal fillagring kan väljas uttryckligen för utvecklingstester med `SMARTSEARCH_UPLOAD_STORAGE=local`.
