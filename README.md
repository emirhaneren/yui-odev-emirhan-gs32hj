# Financial System API

Java ve Spring Boot kullanılarak geliştirilmiş, müşterilerin finansal hesaplarını yönetebildiği ve hesaplar arasında para transferi gerçekleştirebildiği RESTful finansal işlem uygulaması.

Proje; para yatırma, para çekme, para transferi ve finansal işlem geçmişinin takip edilmesi gibi temel bankacılık işlemlerini destekler. Finansal hareketlerin kayıt altına alınması ve tutarlılığının korunması hedeflenmiştir.

## İçindekiler

- [Proje Özellikleri](#proje-özellikleri)
- [Kullanılan Teknolojiler](#kullanılan-teknolojiler)
- [Veritabanı Tasarımı](#veritabanı-tasarımı)
- [API Endpointleri](#api-endpointleri)
- [Kurulum](#kurulum)
- [Swagger API Dokümantasyonu](#swagger-api-dokümantasyonu)
- [Docker](#docker)
- [Finansal İşlem Güvenliği](#finansal-işlem-güvenliği)

## Proje Özellikleri

### Müşteri Yönetimi
- Yeni müşteri oluşturma.
- Müşteri bilgilerini görüntüleme.
- Müşteriye ait hesapları yönetebilme.

### Hesap Yönetimi
- Müşteriye birden fazla hesap tanımlayabilme.
- Hesap detaylarını ve güncel bakiyeyi görüntüleme.
- Hesap durumlarını yönetebilme.
- Farklı para birimleriyle hesap oluşturabilme.

### Finansal İşlemler
- Hesaba para yatırma.
- Hesaptan para çekme.
- Müşteriler arasında para transferi.
- Finansal işlem geçmişini görüntüleme.
- İşlem türü, durumu ve tarih aralığına göre filtreleme.

### Finansal Kayıt ve Takip
- Her finansal işlem için işlem kaydı oluşturma.
- Borç ve alacak hareketlerini ayrı ayrı kaydetme.
- Hesap bakiyelerinin muhasebe kayıtlarıyla tutarlılığını koruma.
- Tekrarlanan isteklerin önlenmesi için Idempotency mekanizması.

## Kullanılan Teknolojiler

| Teknoloji | Kullanım amacı |
|---|---|
| Java 21 | Programlama dili |
| Spring Boot 4.2.0 | Backend geliştirme |
| Spring Data JPA | Veritabanı işlemleri |
| Spring Validation | İstek doğrulama |
| PostgreSQL 18 | İlişkisel veritabanı |
| Hibernate | ORM |
| Flyway | Veritabanı migration yönetimi |
| Maven | Bağımlılık ve build yönetimi |
| Springdoc OpenAPI | Swagger API dokümantasyonu |
| Docker | Container altyapısı hazırlığı |

## Veritabanı Tasarımı

Veritabanı ilişkisel yapıda tasarlanmıştır.

### Tablolar

| Tablo | Açıklama |
|---|---|
| `customers` | Müşteri bilgileri |
| `accounts` | Müşteri ve sistem hesapları |
| `currencies` | Para birimleri |
| `transactions` | Finansal işlem kayıtları |
| `ledger_entries` | Borç ve alacak hareketleri |
| `idempotency_keys` | Tekrarlanan isteklerin kontrolü |

### Entity İlişkileri

```mermaid
erDiagram
    CUSTOMERS ||--o{ ACCOUNTS : sahiptir
    CURRENCIES ||--o{ ACCOUNTS : kullanilir
    CURRENCIES ||--o{ TRANSACTIONS : kullanilir
    ACCOUNTS o|--o{ TRANSACTIONS : kaynak
    ACCOUNTS o|--o{ TRANSACTIONS : hedef
    TRANSACTIONS ||--o{ LEDGER_ENTRIES : olusturur
    ACCOUNTS ||--o{ LEDGER_ENTRIES : hareketleri
    CUSTOMERS ||--o{ IDEMPOTENCY_KEYS : kullanir
    TRANSACTIONS o|--o{ IDEMPOTENCY_KEYS : iliskilidir
```
![Capture.PNG](src/main/resources/static/Capture.PNG)
### Desteklenen Para Birimleri

- TRY – Türk Lirası
- USD – Amerikan Doları
- EUR – Euro

Her hesap tek bir para birimiyle çalışır. Para birimleri arasında otomatik dönüşüm yapılmaz.

## API Endpointleri

API'ler `/api/v1` temel yolu üzerinden sunulmaktadır.

### Customer API

| HTTP Metodu | Endpoint | Açıklama |
|---|---|---|
| POST | `/api/v1/customers` | Yeni müşteri oluşturur. |
| GET | `/api/v1/customers/{customerId}` | Müşteri bilgilerini getirir. |

### Account API

| HTTP Metodu | Endpoint | Açıklama |
|---|---|---|
| POST | `/api/v1/accounts` | Yeni hesap oluşturur. |
| GET | `/api/v1/accounts/{accountId}` | Hesap detaylarını getirir. |
| GET | `/api/v1/accounts/customer/{customerId}` | Müşterinin hesaplarını listeler. |

### Transaction API

| HTTP Metodu | Endpoint | Açıklama |
|---|---|---|
| POST | `/api/v1/transactions/deposit` | Hesaba para yatırır. |
| POST | `/api/v1/transactions/withdraw` | Hesaptan para çeker. |
| POST | `/api/v1/transactions/transfer` | Hesaplar arasında para transferi yapar. |
| GET | `/api/v1/transactions/...` | Hesap işlem geçmişini getirir. |

İşlem geçmişi endpoint'i; işlem türü, işlem durumu, başlangıç ve bitiş tarihi ile sayfalama parametreleri üzerinden filtrelenebilir. Tam endpoint ve parametre detayları Swagger dokümantasyonunda yer almaktadır.

### Idempotency

Para yatırma, para çekme ve para transferi isteklerinde `Idempotency-Key` HTTP header'ı zorunludur.

Örnek:

```http
Idempotency-Key: transfer-request-001
```

Bu mekanizma aynı isteğin tekrar gönderilmesi durumunda finansal işlemin birden fazla kez gerçekleştirilmesini önlemeye yardımcı olur.

## Kurulum

### Gereksinimler

- Java 21
- Maven
- PostgreSQL 18
- IntelliJ IDEA (önerilir)

### 1. Projeyi klonlama

```bash
git clone <repository-url>
cd financial-system
```

### 2. Ortam değişkenlerini oluşturma

Proje ana dizininde `.env` dosyası oluşturun.

```dotenv
POSTGRES_DB=financial_db
POSTGRES_USER=postgres
POSTGRES_PASSWORD=your_database_password
```

`.env` dosyası GitHub'a gönderilmemelidir. Bunun için `.gitignore` içerisine eklenmelidir.

```gitignore
.env
```

### 3. Veritabanını oluşturma

PostgreSQL üzerinde `financial_db` isimli veritabanını oluşturun.

### 4. Uygulamayı çalıştırma

Proje ana dizininde:

```bash
mvn spring-boot:run
```

Uygulama varsayılan olarak aşağıdaki adreste çalışır:

```text
http://localhost:8080
```

Flyway migration'ları uygulama başlangıcında çalıştırılır. Hibernate `validate` modunda mevcut şemayı doğrular.

## Swagger API Dokümantasyonu

Proje içerisinde Swagger UI entegrasyonu bulunmaktadır.

Uygulama çalıştıktan sonra aşağıdaki adresten API dokümantasyonuna erişilebilir:

```text
http://localhost:8080/swagger-ui/index.html
```

OpenAPI JSON çıktısı:

```text
http://localhost:8080/v3/api-docs
```

Swagger üzerinden endpointler incelenebilir, istek örnekleri görüntülenebilir ve API çağrıları test edilebilir.

## Docker

Proje, Docker ortamına taşınabilecek şekilde hazırlanmıştır.

Proje ana dizininde aşağıdaki dosyalar bulunmaktadır:

- `Dockerfile`
- `docker-compose.yml`
- `.dockerignore`
- `.env`

Docker kurulumu bulunan bir ortamda uygulama ve PostgreSQL birlikte başlatılabilir:

```bash
docker compose up --build -d
```

Container durumlarını görüntülemek için:

```bash
docker compose ps
```

Logları takip etmek için:

```bash
docker compose logs -f
```

Uygulamayı durdurmak için:

```bash
docker compose down
```

PostgreSQL verileri Docker volume içerisinde kalıcı olarak saklanır.

## Finansal İşlem Güvenliği

Projenin finansal veri tutarlılığını korumak amacıyla aşağıdaki mekanizmalar kullanılmaktadır:

- **Transaction Management:** Finansal işlemlerin veritabanı transaction'ları içerisinde gerçekleştirilmesi.
- **Pessimistic Locking:** Eş zamanlı hesap güncellemelerinde hesapların kilitlenerek tutarsızlıkların önlenmesi.
- **Idempotency:** Aynı isteğin birden fazla kez işlenmesinin engellenmesi.
- **Ledger Entries:** Finansal hareketlerin borç ve alacak kayıtlarıyla izlenmesi.
- **BigDecimal:** Para hesaplamalarında hassasiyet kaybının önlenmesi.
- **Database Constraints:** Benzersizlik ve veri bütünlüğü kurallarının veritabanı seviyesinde korunması.

---

## Proje Hakkında

Bu proje; Spring Boot, PostgreSQL, ilişkisel veritabanı tasarımı, REST API geliştirme, finansal işlem yönetimi, eş zamanlılık kontrolü ve Docker altyapısı konularını kapsayan bir backend geliştirme çalışmasıdır.