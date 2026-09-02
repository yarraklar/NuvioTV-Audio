# NuvioTV External Media Fork Rehberi

Bu belge, bu forkta Media3/ExoPlayer için eklenen external audio desteğinin bakım ve doğrulama rehberidir. Amaç upstream davranışını korurken, sunucu tarafından video zaman çizelgesine önceden hazırlanmış doğrudan ses dosyalarını oynatıcıdaki normal ses seçimine eklemektir.

## 1. Amaç ve kapsam

Desteklenen akış:

- Video, oynatmanın ana kaynağı ve ana zaman çizelgesidir.
- Enabled ve manifestinde `audio` resource'u ilan eden addon'lar, canonical content type ve video ID ile arka planda paralel sorgulanır.
- Addon sonuçları tamamlandıkça kurulum sırası korunarak yayınlanabilir; tek addon hatası diğer sonuçları engellemez.
- Sıfır veya daha fazla external audio track, Media3 ile video kaynağına eklenir.
- External track normal ses menüsünde embedded track'lerle birlikte görünür ve mevcut `TrackSelectionOverride` yolu ile seçilir.
- Audio addon sorguları ana video kaynağı hazırlandıktan sonra arka planda başlar; sonuç için video playback beklemez. İlk oynatılabilir kareden önce gelen sonuçlar bekletilir, kare açıldıktan sonra uygulanır. Sonradan gelen external track otomatik seçilmez, yalnız ses menüsüne eklenir.
- Transient (geçici) yükleme hatalarında external track korunur ve Media3 normal retry/recovery akışı çalışır; yalnızca Media3'ün artık retry yapmayacağı terminal durumda yalnız o track çıkarılır; video, embedded track'ler, subtitle konfigürasyonları, konum ve play/pause durumu korunarak kaynak yeniden kurulur.

Bu PoC'nin kapsamı dışındakiler:

- MPV external audio
- HLS/DASH external audio manifestleri
- PAL speed-up/down, offset, drift correction veya runtime senkronizasyon
- External audio üreten server implementasyonu

## 2. Gerçek mimari

```text
Server/addon/application integration
        |
        | GET {addonBase}/audio/{type}/{videoId}.json
        v
ExternalAudioRepository (parallel, ordered, failure-isolated discovery)
        |
        | progressive List<ExternalAudioTrack> emissions
        v
ExternalAudioAddonSession (token/generation/content-identity guard,
                           first-playable gate, duplicate suppression)
        |
ExternalAudioPlayerIntegration (navigation tracks + addon tracks -> mergeExternalAudioTracks)
        |
        | active tracks + generation-protected error callback
        v
PlayerRuntimeController (small lifecycle/selection hooks)
        |
        v
PlayerMediaSourceFactory -> custom Media3 composition boundary
        |
        +-- video MediaSource (child 0, master timeline)
        |     +-- existing embedded audio/subtitle tracks
        |     +-- existing MediaItem.SubtitleConfiguration list
        |
        +-- external ProgressiveMediaSource (child 1..n)
              +-- independent URL and HTTP headers
              +-- extractor tags audio Format.metadata with stable model id
              +-- ExternalAudioLoadErrorHandlingPolicy delegates to the player policy
                  and correlates per-load decisions by loadTaskId
        |
        v
MergingMediaSource(adjustPeriodTimeOffsets=false, clipDurations=false)
        |
        v
ExoPlayer track discovery -> existing audio menu -> TrackSelectionOverride
```

`MergingMediaSource` yalnızca external track varsa oluşturulur. External liste boşsa mevcut video `MediaSource` nesnesi doğrudan döndürülür. Late-arrival recomposition ve terminal-failure rebuild tek bir controller mutex'i üzerinden serialize edilir; ikisi aynı anda kaynak ağacını değiştiremez.

Fork-owned implementation `com.nuvio.tv.custom.externalaudio` altında tutulur: `model` veri sözleşmesini, `addon` discovery/DTO/mapper/repository katmanını, `session` late-arrival state machine'ini, `failure` stale load guard'ını, `media3` source/format/policy katmanını ve `integration` yalnız player lifecycle hook'larını içerir. Upstream player dosyalarında implementation detayı değil, bu sınırları çağıran küçük hook'lar kalır.

## 3. Değişen ve eklenen dosyalar

### Fork-owned üretim dosyaları (`com.nuvio.tv.custom.externalaudio`)

- `app/src/main/java/com/nuvio/tv/custom/externalaudio/model/ExternalAudioTrack.kt`: `ExternalAudioTrack` kontratını ve navigation için fail-closed JSON encode/decode yardımcılarını içerir. Boş `id`, `url` veya `label` kayıtları elenir; aynı ID bir kez kabul edilir. `language` gerçek opsiyonel alandır (`val language: String? = null`); JSON'da alan hiç gönderilmezse track decode edilir.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioRepository.kt`: yalnız content type, canonical video ID ve opsiyonel progressive callback alan addon discovery kontratıdır.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioResponseDto.kt`: addon `audios` response listesini toleranslı biçimde taşır.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioMapper.kt`: geçerli audio kayıtlarını addon-namespaced stabil ID'li `ExternalAudioTrack` listesine map eder. Effective ID `percentEncode(addonId)::percentEncode(rawTrackId)` biçimindedir; http(s) olmayan URL, bozuk headers tipi veya eksik zorunlu alan tek kaydı eler ama listeyi bozmaz; aynı addon içinde duplicate raw ID'de ilk geçerli kayıt korunur.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioRepositoryImpl.kt`: enabled/uyumlu audio addon'larını 5 dakikalık addon-başı timeout (`ExternalAudioAddons.PER_ADDON_TIMEOUT_MS = 300_000`) ve supervisor izolasyonuyla paralel sorgular; progressive ve final listelerde kurulum sırasını korur. Yüklü addon akışı 750 ms beklenir (`INSTALLED_ADDONS_WAIT_MS`); addon listesi bu pencerede boş kalırsa discovery video-only playback'i engellemeden boş döner. Endpoint yalnız type + video ID taşır (opt-in stream context açıkken ek query parametreleri eklenir; aşağıya bakın).
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/media3/ExternalAudioFormatMetadata.kt`: stabil model ID'sini `NUVIO_EXTERNAL_AUDIO_ID` metadata anahtarıyla Media3 `Format` nesnesine yazar ve okur. Media3 internal `Format.id` biçiminden bağımsızdır.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/media3/ExternalAudioMediaSource.kt`: video-first `MergingMediaSource` bileşimini, external audio formatlarını etiketleyen extractor wrapper'ları, policy-korelasyonlu terminal karar raporlayıcısını (`ExternalAudioLoadErrorReporter`) ve player policy'sini delege eden `ExternalAudioLoadErrorHandlingPolicy`'yi içerir.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/session/ExternalAudioAddonSession.kt`: late-arrival oturum durumunu tutar: `ExternalAudioContentIdentity` (type+videoId), `canonicalExternalAudioType` (`tv`→`series`, null/blank reddeder), saf birleştirme yardımcısı `mergeExternalAudioTracks` (route öncelikli, failed-ID filtreli, `distinctBy(id)` sıra koruyucu) ve opaque token/generation/first-playable-gate semantiğiyle `ExternalAudioAddonSession`.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/integration/ExternalAudioPlayerIntegration.kt`: aktif/başarısız track yönetimi, audio-addon yaşam döngüsü hook'ları ve konum/durum koruyarak yeniden kuran tek serileştirilmiş `recomposeSources` yolunu içerir.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/failure/ExternalAudioLoadErrorGenerationGuard.kt`: eski veya release edilmiş Media3 load callback'lerini yeni playback'e geçirmeyen generation guard'dır.
- `app/src/main/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioAddons.kt`: audio addon hattının ayar sabitleri — `PER_ADDON_TIMEOUT_MS = 300_000` (addon-başı bekleme penceresi) ve `CLIENT_READ_TIMEOUT_MS = 330_000` (dedike HTTP client'ın read timeout'u; NetworkModule tüketir). Tek doğruluk kaynağı burasıdır.
- `app/src/main/java/com/nuvio/tv/data/repository/SubtitleAddons.kt`: subtitle addon hattının birebir karşılığı — `PER_ADDON_TIMEOUT_MS = 300_000`, `CLIENT_READ_TIMEOUT_MS = 330_000`.

### Değişen üretim dosyaları

- `app/src/main/java/com/nuvio/tv/ui/navigation/Screen.kt`: `Player.createRoute` için opsiyonel `externalAudioTracks` parametresi ekler ve listeyi URL-encoded JSON olarak taşır.
- `app/src/main/java/com/nuvio/tv/data/remote/api/AddonApi.kt`: tek URL argümanlı external audio Retrofit sınırını tanımlar.
- `app/src/main/java/com/nuvio/tv/core/di/NetworkModule.kt`: debug `HttpLoggingInterceptor` çıktısı `sanitizeHttpLogMessage` üzerinden geçirilir; query string içeren istek URL'leri Logcat'e `<url-redacted>` olarak yazılır. Böylece audio endpoint'teki video ID sorgusu log'a düşmez. Davranış `NetworkLoggingSanitizationTest` ile korunur. Ayrıca audio ve subtitle addon hatları için dedike uzun-timeout client'lar sağlar: `@Named("audioAddon")` ve `@Named("subtitleAddon")` OkHttpClient (readTimeout = ilgili `*_CLIENT_READ_TIMEOUT_MS`, 330 sn) → Retrofit → AddonApi zinciri. Bu nitelikli bağlamalar YALNIZ `ExternalAudioRepositoryImpl` ve `SubtitleRepositoryImpl` tarafından `@param:Named(...)` ile enjekte edilir; stream/meta/catalog/addon repository'leri niteliksiz paylaşılan client'ı (60 sn) kullanmaya devam eder. DİKKAT: injection noktasında `@Named` niteleyicisi unutulursa Dagger sessizce 60 sn'lik paylaşılan client'ı bağlar — uzun pencere sessizce devre dışı kalır (bu hata bir kez yaşandı, `ea2d9e823` ile düzeltildi).
- `app/src/main/java/com/nuvio/tv/core/di/RepositoryModule.kt`: external audio repository Hilt binding'ini içerir.
- `app/src/main/java/com/nuvio/tv/ui/navigation/NuvioNavHost.kt`: opsiyonel navigation argümanını bildirir.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerNavigationArgs.kt`: external audio JSON listesini güvenli biçimde decode eder.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerViewModel.kt`: `ExternalAudioRepository`'yi controller'a enjekte eder.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt`: mevcut video/subtitle/cache/performance hattını korur; custom `composeExternalAudioSources(...)` sınırına video source'u, active external list'i, mevcut load-error policy'yi ve header sanitizer'ı geçirir; audio-delay wrapper'ı birleşimden sonra bir kez uygular.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeController.kt`: fork-owned audio/session state'i barındırmak yerine `ExternalAudioPlayerIntegration` için tek custom alan sağlar; player, subtitle ve timeline state'i upstream controller'da kalır.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerInitialization.kt`: ilk ExoPlayer kaynak kurulumundan önce `prepareExternalAudioAddonSession()`, listener kurulumundan sonra `startExternalAudioAddonQuery()` çağrılır; gerçek ilk kare callback'i ve tunneled synthetic-first-frame dalından `markExternalAudioPlaybackReady()` tetiklenir. MPV dalına audio query eklenmez.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerLifecycle.kt`: tek `externalAudioIntegration.release()` hook'u ile eski load callback'lerini, job/session/token state'ini geçersiz kılar.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerStreams.kt`: stream rebuild yolunda external kaynakları korur; ana stream değiştiğinde tek reset hook'u ile önceki stream'e ait external listeyi temizler.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerTrackSelection.kt`: subtitle kaynak yenilemesinde seçili external audio'nun stabil ID'sini yakalar ve yeni birleşime external track'leri yeniden ekler.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerTracks.kt`: Media3 track'lerini modele eşler; external için `ExternalAudioTrack.id`, embedded için mevcut `Format.id` davranışını kullanır.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerUiState.kt`: audio track UI modeline opsiyonel `externalAudioTrackId` ekler.
- `app/src/main/java/com/nuvio/tv/data/repository/SubtitleRepositoryImpl.kt`: yalnız ağ penceresi/DI kablolaması değişti — addon-başı timeout `SubtitleAddons.PER_ADDON_TIMEOUT_MS` (300 sn) oldu ve `AddonApi` artık `@param:Named("subtitleAddon")` client'tan gelir. Subtitle seçim/kalıcılık/sidecar/legacy-reload mantığına hiçbir dokunuş yapılmadı (AGENTS.md kısıtı korunur).
- `app/src/main/java/com/nuvio/tv/ui/screens/stream/StreamScreenViewModel.kt`: `fetchSubtitlesForExternalPlayer` (harici oynatıcıya altyazı iletme) yolu oynatıcıyı başlatmadan önce subtitle cevabını BEKLEDİĞİ için kendi 20 sn bütçesiyle (`withTimeoutOrNull(20_000L)`) sınırlandı; aksi halde askıda bir addon harici oynatıcı başlatmasını dakikalarca geciktirebilirdi (`f268c6c00`). Oynatıcı içi yollar 300 sn pencerede kalır.
- `README.md`: bu bakım rehberine kısa yönlendirme ekler.

MPV controller dosyaları, Trakt/resume/progress kodu ve HDR/Dolby Vision video hattı değiştirilmemiştir.

### Eklenen test dosyaları

- `app/src/test/java/com/nuvio/tv/custom/externalaudio/model/ExternalAudioTrackJsonTest.kt`: round-trip, bozuk JSON ve doğrulama davranışını test eder.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioMapperTest.kt`: response doğrulama, fail-closed mapping ve addon-namespaced ID davranışını test eder.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/addon/AddonMapperAudioResourceTest.kt`: mevcut manifest mapper'ın `audio` resource ve prefix bilgisini değiştirmeden koruduğunu karakterize eder.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/addon/ExternalAudioRepositoryImplTest.kt`: discovery filtrelerini, endpoint üretimini, gerçek concurrency gate'lerini, hata izolasyonunu ve progressive/final sıralamayı test eder.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/media3/ExternalAudioCompositionTest.kt`: video-first sırasını, `adjustPeriodTimeOffsets=false`, `clipDurations=false` ve external-yok fast path'ini doğrular. Vendored API davranışındaki değişiklikleri erken yakalamak için Media3 private alanlarını reflection ile kontrol eden bilinçli bir compatibility tripwire'dır.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/media3/ExternalAudioFormatMetadataTest.kt`: stabil kimliğin Media3 ID rewrite sonrasında kaldığını ve model metadata'sının container içinden gelen sahte aynı anahtara üstün geldiğini doğrular.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/PendingAudioSelectionMatcherTest.kt`: aynı label/language değerlerine rağmen stabil ID eşleşmesini ve embedded fallback davranışını test eder.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/media3/ExternalAudioFailurePolicyTest.kt`: Media3 ile hizalanmış terminal/duplicate hata fallback'ini, transient retry'da track korunmasını, stale generation ve release invalidation davranışını test eder.
- `app/src/test/java/com/nuvio/tv/core/di/NetworkLoggingSanitizationTest.kt`: debug network log'unun query string içeren URL'leri Logcat'e yazmadığını doğrular.
- `app/src/test/java/com/nuvio/tv/custom/externalaudio/session/ExternalAudioAddonSessionTest.kt`: type canonicalization, route/addon merge önceliği, failed-ID filtresi, pre-gate bekletme/tek seferlik flush, duplicate bastırma, stale token/identity reddi ve release invalidation davranışlarını test eder.

## 4. Önemli semboller

- `ExternalAudioTrack`: dış kontrat modeli.
- `encodeExternalAudioTracks` / `decodeExternalAudioTracks`: navigation taşıma formatı.
- `EXTERNAL_AUDIO_ID_METADATA_KEY`: stabil metadata anahtarı (`NUVIO_EXTERNAL_AUDIO_ID`).
- `Format.withExternalAudioTrackMetadata`: external track ID, label ve language değerlerini audio formatına yazar.
- `Format.externalAudioTrackId`: stabil ID'yi metadata'dan okur.
- `composeExternalAudioSources`: video-first Media3 birleşimini kurar.
- `ExternalAudioExtractorsFactory`: yalnızca external kaynağın audio formatlarını etiketler.
- `ExternalAudioLoadDecision` / `ExternalAudioLoadErrorReporter`: Media3 policy kararını `loadTaskId` ile korele eder; yalnız gerçekten terminal olan yüklemeyi bir kez raporlar.
- `ExternalAudioLoadErrorHandlingPolicy`: player'ın mevcut `PlayerLoadErrorHandlingPolicy`'sini delege eden ince sarmalayıcı; retry kararı her zaman delegate'ten gelir.
- `canonicalExternalAudioType`: `tv`→`series` canonicalization'ı; null/blank type kimlik üretmez.
- `mergeExternalAudioTracks`: route + addon track listelerini sıra koruyarak birleştirir, failed-ID'leri eler, duplicate ID'de route/ilk kaydı tutar.
- `ExternalAudioAddonSession`: opaque token, generation/content-identity guard, pre-gate bekletme (`pending`) ve tek seferlik flush semantiği.
- `prepareExternalAudioAddonSession` / `startExternalAudioAddonQuery` / `markExternalAudioPlaybackReady`: player initialization'a bağlı audio-addon yaşam döngüsü; query yalnız type + canonical video ID gönderir.
- `recomposeExternalAudioSources`: late-arrival ve terminal-failure yeniden kurulumunu serialize eden, konum/playWhenReady/subtitle yapılandırması koruyan suspend yol.
- `ExternalAudioLoadErrorGenerationGuard`: eski/release edilmiş source callback'lerinin yeni playback'i bozmasını engeller.
- `activeExternalAudioTracks`: başarısız track'leri filtreler.
- `handleExternalAudioLoadError`: terminal hatada track'i bir kez işaretler ve konum/durum koruyan recomposition'ı schedule eder.
- `namespaceExternalAudioTrackId`: `percentEncode(addonId)::percentEncode(rawTrackId)` effective stabil ID üretimi.
- `sanitizeHttpLogMessage`: network log'larından query string'li URL'leri kırmızıya çeviren sınır.
- `findPendingAudioSelectionIndex`: external ID öncelikli, embedded için mevcut name/language fallback eşlemesini yapar.

## 5. Media3 ve MergingMediaSource davranışı

Bu repository'deki vendored Media3 1.8.0 AAR bytecode'u üzerinde aşağıdakiler doğrulandı:

- `MergingMediaSource(false, false, sources)` yapıcısı mevcuttur.
- İlk child'ın media item/timeline'ı birleşimin ana timeline'ıdır. Bu nedenle video her zaman child 0'dır.
- `clipDurations=false`, external kaynağın süresinin video süresini kısaltmasına izin vermez.
- `adjustPeriodTimeOffsets=false`, player tarafında başlangıç offset'i üretmez.
- `MergingMediaPeriod`, child track'lerinin `Format.id` ve `TrackGroup.id` değerlerini `childIndex:originalId` biçiminde yeniden yazabilir.

Son madde Media3 internal implementation detail'dır; uygulama kontratı değildir. Kod `0:` veya `1:` prefix'ini parse etmez, üretmez ya da stabil kabul etmez. External kimlik şu şekilde korunur:

```text
ExternalAudioTrack.id
  -> extractor output Format.metadata[NUVIO_EXTERNAL_AUDIO_ID]
  -> Media3 merge (Format.id değişebilir, metadata korunur)
  -> track discovery externalAudioTrackId
  -> UI/persistence/restore stable id
```

### Transient ve terminal yükleme hatası semantiği

External audio kaynakları `PlayerLoadErrorHandlingPolicy`'yi delege eden `ExternalAudioLoadErrorHandlingPolicy` ile kurulur; retry kararı her zaman player'ın mevcut policy'sinden gelir. Vendored Media3 1.8.0 bytecode'u üzerinde doğrulanan karar akışı:

- Policy `C.TIME_UNSET` döndürürse yüklemeyen non-retriable'dır.
- `errorCount > minimumLoadableRetryCount` ise retry'lar tükenmiştir (retries exhausted).
- Sonlu bir delay dönerse hata transient'tir; track korunur ve Media3 normal retry/recovery yapar.
- `wasCanceled=true` tek başına terminal işareti değildir: non-retriable + canceled gerçek terminaldir; retries-exhausted + canceled deferred retry olabilir ve track korunur.

Karar ile event sonucu `loadTaskId` üzerinden eşleştirilir (`ExternalAudioLoadErrorReporter`); terminal sonuç yalnız bir kez raporlanır, duplicate/stale/release sonrası callback'ler yok sayılır. Terminal fallback, late-arrival recomposition ile aynı mutex'i paylaşır.

Embedded audio track'leri mevcut Media3 `Format.id` ve UI yolunu kullanmaya devam eder. External seçim de mevcut flattened track group ve `TrackSelectionOverride` mekanizmasını kullanır; yalnızca ses seçmek için player prepare edilmez veya konum sıfırlanmaz.

## 6. Subtitle davranışı

- Embedded subtitle'lar video kaynağının track'leri olarak kalır.
- Stremio addon subtitle hot-sidecar hattı değiştirilmemiştir.
- Local/corrected SRT, yeni bir subtitle sistemi eklemek yerine mevcut addon subtitle pipeline'ına verilmelidir.
- Mevcut `MediaItem.SubtitleConfiguration` listesi ilk kurulumda olduğu gibi korunur.
- Legacy subtitle reload bir MediaSource rebuild gerektirdiğinde external audio listesi tekrar bileşime eklenir.
- Reload öncesi seçili external audio stabil ID ile geri yüklenir; embedded audio için mevcut name/language fallback davranışı korunur.
- External audio recomposition (late-arrival ve terminal fallback) o anda player'daki `currentMediaItem.localConfiguration.subtitleConfigurations` listesini yakalayıp yeni kaynağa aynen taşır; aynı ExoPlayer örneği korunduğu için subtitle OFF durumu ve sidecar subtitle state subtitle sistemine ait kalır. Yeni external track otomatik seçilmez.
- Existing subtitle persistence, selected subtitle ve subtitle UI davranışına müdahale edilmemiştir; bu fork'un addon-audio çalışması (Task 1–8) hiçbir subtitle implementation/test dosyasını değiştirmemiştir.

## 7. Addon discovery / local server / player kontratı

Uyumlu bir addon manifesti `audio` resource'u ilan etmelidir. `audio` standart bir Stremio resource'u DEĞİLDİR; Nuvio fork'una özgü bir extension'dır ve normal stream/subtitle resource davranışını değiştirmez. Mevcut manifest parser bilinçli olarak değiştirilmemiş, yalnız karakterize edilmiştir (`AddonMapperAudioResourceTest`).

Örnek manifest:

```json
{
  "id": "com.example.turkish.audio",
  "name": "Turkish Audio",
  "version": "1.0.0",
  "resources": ["audio"],
  "types": ["movie", "series"]
}
```

Resource type listesi ve önce resource-level, yoksa top-level `idPrefixes` video ID ile eşleşmelidir. Uygulama içindeki `tv` type'ı endpoint için `series` olarak canonicalize edilir.

Repository yalnız aşağıdaki endpoint'i üretir:

```text
{addonBasePath}/audio/{encodedType}/{encodedVideoId}.json{addonBaseQuery}
```

Film örneği:

```text
GET http://192.168.1.50:5050/audio/movie/tt15239678.json
```

Dizi örneği (Nuvio'nun subtitle/stream addonlarında kullandığı canonical series video ID aynen kullanılır):

```text
GET http://192.168.1.50:5050/audio/series/tt1234567:1:3.json
```

Type ve video ID ayrı path segmentleri olarak encode edilir (`URLEncoder`, `+`→`%20`); addon base path'i ve mevcut query string'i korunur. Varsayılan olarak repository kontratına selected stream URL, playback header, debrid URL/token, auth header, video hash veya filename verilmez. Addon response'u `audios` listesi içeren bir JSON nesnesidir.

#### Opsiyonel stream context paylaşımı (opt-in, default KAPALI)

Kullanıcı **Ayarlar → Oynatma → Ses → "Ses eklentileriyle akış bilgisini paylaş"** anahtarını açarsa (DataStore key: `audio_addon_share_stream_context_enabled`, default `false`), audio addon discovery isteğine seçili playback akışını tanımlayan dört opsiyonel query parametresi eklenir. Bu parametreler **yalnızca** `audio` resource isteklerine eklenir; stream/subtitle/meta addon çağrıları ve diğer hiçbir istek etkilenmez. Header/Authorization yapısal olarak iletilemez (`ExternalAudioStreamContext` modelinde bu alanlar yoktur).

```text
GET {addon}/audio/movie/tt15239678.json?token=addon-token
    &streamUrl=<percent-encoded secili stream URL>
    &filename=<percent-encoded dosya adi>
    &videoSize=<bayt, Long.toString>
    &videoHash=<varsa hash>
```

Kurallar:
- Boş/atanmış alanlar atlanır; dört alan da boşsa hiçbir parametre eklenmez.
- Tüm değerler `URLEncoder`(UTF-8, `+`→`%20`) ile encode edilir; addon'un kendi query'si (`?token=...`, flag-style `?debug` dahil) aynen korunur; sonda çıplak `?` normalize edilir.
- Ayar okunamazsa fail-closed davranılır: context gönderilmez, legacy istek yapılır.
- Toggle playback sırasında değiştirilirse etkisi bir sonraki audio sorgusunda görülür.
- Güvenlik notu: opt-in açıkken signed debrid URL'si audio addon'a gider — yalnızca kendi kontrolündeki addon'lar için aç. OkHttp BASIC log'ları `sanitizeHttpLogMessage` ile kırmızıya çekilir; Sentry breadcrumb'ları query olmadan host+path tutar.

Server tarafında okuma örneği (Flask): `flask.request.args.get('streamUrl')`.

### Effective stabil ID

Addon-namespaced effective ID `namespaceExternalAudioTrackId` ile üretilir:

```text
effectiveId = percentEncode(addonId) + "::" + percentEncode(rawTrackId)
```

İki addon aynı raw ID'yi döndürse bile (`com.foo.audio::tr-dub` vs `com.bar.audio::tr-dub`) track'ler ayrı kalır. Aynı addon içinde duplicate raw ID'de ilk geçerli kayıt deterministik olarak korunur. ID asla URL/token gibi geçici değerlerden türetilmez.

Player'a verilen her external audio nesnesi:

```json
{
  "id": "tr-dub-v1",
  "url": "http://127.0.0.1:8765/audio/movie-tr.m4a",
  "label": "Türkçe Dublaj",
  "language": "tr",
  "headers": {
    "Authorization": "Bearer example"
  }
}
```

Zorunlu alanlar:

- `id`: içerik/track kapsamında benzersiz ve tekrar üretilebilir stabil kimlik.
- `url`: Media3'ün okuyabileceği doğrudan progressive audio dosyası URL'si.
- `label`: audio menüsünde gösterilecek ad.

Opsiyonel alanlar:

- `language`: tercihen BCP-47/ISO dil kodu; örneğin `tr`, `en`, `pt-BR`.
- `headers`: yalnız bu external kaynağa uygulanacak HTTP header map'i.

Uygulamaya entegrasyon noktası:

```kotlin
Screen.Player.createRoute(
    streamUrl = videoUrl,
    title = title,
    externalAudioTracks = listOf(externalTrack) // opsiyonel: manuel/statik liste
)
```

### Late-arrival playback lifecycle

Audio addon sonuçları video açılışını beklemez. Gerçek akış:

1. `initializePlayer` ilk ExoPlayer kaynağını hazırlamadan hemen önce `prepareExternalAudioAddonSession()` çalışır: yeni content identity için token üretilir, eski job/session temizlenir ve navigation listesi yalnızca identity eşleşiyorsa taban olarak alınır.
2. İlk kaynak `setMediaSource`/`prepare()` ile değişmeden kurulur; listener'lar takıldıktan sonra `startExternalAudioAddonQuery()` arka planda (controller scope) başlar.
3. Gate kapalıyken (ilk oynatılabilir kare öncesi) gelen progressive sonuçlar `ExternalAudioAddonSession` içinde bekletilir; gerçek ilk kare callback'i veya tunneled synthetic-first-frame dalı `markExternalAudioPlaybackReady()` çağırınca bir kez flush edilir.
4. Gate açıldıktan sonra gelen her değişiklik anında uygulanır: `mergeExternalAudioTracks` ile birleştirilir, liste gerçekten değiştiyse tek serileştirilmiş `recomposeExternalAudioSources` yolu konum/playWhenReady/subtitle yapılandırmasını koruyarak kaynağı yeniden kurar.
5. Yeni track hiçbir zaman otomatik seçilmez; yalnız ses menüsüne eklenir. Stale generation/content identity, duplicate emission ve release sonrası callback'ler etkisizdir.

Bir audio addon cevap vermezse/hata verirse diğer addon sonuçları korunur; tüm discovery boş dönerse video external audio olmadan normal açılır. URL doğrudan progressive ses dosyası olmalıdır (ör. M4A/AAC/MP3 veya vendored extractor'ların desteklediği başka container). External HLS/DASH manifest desteği bu PoC'de yoktur.

#### Late-arrival zaman bütçeleri (audio + subtitle)

Addon cevap penceresi bilinçli olarak cömert tutulur, çünkü gerçek senkron sunucuları düzeltilmiş ses/altyazıyı dakikalar sonra üretebilir. Oynatıcı hiçbir adımda bu beklemeyle bloklanmaz — sonuçlar geldiği an progressive emission ile menüye düşer:

| Hat | Addon-başı bekleme | HTTP read timeout | Client |
|---|---|---|---|
| Audio addon | 300 sn (`ExternalAudioAddons.PER_ADDON_TIMEOUT_MS`) | 330 sn | `@Named("audioAddon")` |
| Subtitle addon (oynatıcı içi) | 300 sn (`SubtitleAddons.PER_ADDON_TIMEOUT_MS`) | 330 sn | `@Named("subtitleAddon")` |
| Harici oynatıcıya altyazı | 20 sn (eski bütçe, `withTimeoutOrNull`) | — | aynı repository, dış sarmalayıcı |
| Stream/meta addon'ları | upstream değerleri (dokunulmadı) | 60 sn | niteliksiz paylaşılan client |

Kural: coroutine penceresi her zaman OkHttp read timeout'undan kısa olmalıdır; aksi halde hata mesajları kafa karıştırır. Sabitler `ExternalAudioAddons.kt` / `SubtitleAddons.kt` içinde tek doğruluk kaynağıdır; `NetworkModule` bunları tüketir.

Test server'ında bu davranış `?delay=<saniye>` query parametresiyle simüle edilir (addon manifest URL'sine eklenir, ör. `http://192.168.1.x:5050/manifest.json?delay=180`): Nuvio parametreyi saklar ve her audio isteğine iletir; sunucu cevabı o kadar bekletir ve track listesi o an menüye düşer.

Server şu garantileri vermelidir:

- Audio başlangıcı video timeline'ının 0 noktasına hazırlanmıştır.
- Süre/timestamp düzeni videoyla uyumludur.
- Seek edilebilir içerikte byte-range/seek davranışı Media3 ile uyumludur.
- Gerekli CORS değil, Android istemcinin HTTP erişimi ve cleartext/TLS politikaları sağlanır.

## 8. Senkronizasyon kontratı

Nuvio bir sync engine değildir. Oynatıcı PAL düzeltmesi, offset, drift correction, time-stretch veya periyodik yeniden hizalama yapmaz.

```text
Video master timeline:  0s -------- 10s -------- 20s -------- 30s
Prepared external:      0s -------- 10s -------- 20s -------- 30s
Player responsibility: select, play, pause and seek both via Media3 merge
Server responsibility: timestamps/content must already match the video timeline
```

Yanlış hazırlanmış bir dosya başta offsetli veya zaman içinde drift ediyorsa düzeltme server/pre-processing katmanında yapılmalıdır.

## 9. Trakt, resume ve seek

- Video child 0 ve master timeline olduğundan süre, seekbar, resume konumu ve progress video üzerinden devam eder.
- External audio seçimi mevcut Media3 track override'ıdır; tek başına seçim player konumunu değiştirmez.
- Hata fallback'i ve late-arrival recomposition `currentPosition` ve `playWhenReady` değerlerini yakalayıp yeni source'u aynı konumdan hazırlar (`player.setMediaSource(mediaSource, positionMs)`); Trakt/resume'in okuduğu timeline değişmez.
- Late-arrival recomposition yalnız external liste gerçekten değiştiğinde çalışır; duplicate emission veya failed-ID filtresiyle aynı kalan listelerde source yeniden kurulmaz ve playback hiç etkilenmez.
- Trakt scrobble/progress, resume store ve start-from-beginning kodları değiştirilmemiştir.
- External source video süresinden kısa/uzun olsa bile `clipDurations=false` video timeline'ını kısaltmaz. Server yine de uyumlu dosya sağlamalıdır.

## 10. Doğrulama checklist'i

### Otomatik doğrulama

Bu refactor sonrası aşağıdaki doğrulamalar 2026-08-29 tarihinde bu workspace'te yeniden çalıştırıldı:

- PASS — `:app:compileFullDebugKotlin` (JDK 21 ile; yalnızca mevcut proje uyarıları).
- PASS — hedefli external-audio koşusu: 11 test sınıfı, toplam 71 test, 0 failure, 0 error, 0 skipped. Sınıf yolları bu rehberdeki `com.nuvio.tv.custom.externalaudio...` package'larıyla çalıştırıldı; upstream hook testleri (`PendingAudioSelectionMatcherTest`, `NetworkLoggingSanitizationTest`, `PlayerMediaSourceFactoryTest`) mevcut yollarında kaldı.
- PASS — `:app:assembleFullDebug`: `app/build/outputs/apk/full/debug/*.apk` altında 5 APK üretildi (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, `universal`). Lokal doğrulamada throwaway keystore yalnız `%TEMP%` altında kullanıldı; repository'ye signing dosyası yazılmadı.
- NOT PASS — [GitHub Actions run 33218433422](https://github.com/yarraklar/NuvioTV-Audio/actions/runs/33218433422), commit `063f6c596`: `:app:assembleFullDebug` sırasında runner shutdown/operation canceled ile yaklaşık 15 dakika sonra kesildi; APK artifact'i yüklenmedi. Log'da uygulama derleme veya signing hatası yoktur; bu sonuç CI runner altyapı kesintisidir. Lokal PASS sonucu yukarıdaki ayrı doğrulamadır.

### Önceki feature doğrulamaları

Aşağıdaki sonuçlar package refactor'ından önceki feature doğrulamalarıdır; bu görev sırasında yeniden çalıştırılmış sayılmaz.

- PASS — External model JSON round-trip ve bozuk girişte fail-closed davranış; `language` alanı JSON'da hiç gönderilmediğinde track decode ediliyor.
- PASS — Audio addon response mapping, addon-namespaced stabil ID ve manifest resource karakterizasyonu.
- PASS — Enabled/type/prefix discovery, query-preserving endpoint, concurrent fetch, addon hata izolasyonu ve kurulum-sıralı progressive/final repository sonuçları.
- PASS — Stabil ID, Media3'ün örnek `1:` Format ID rewrite'ından bağımsız kalıyor.
- PASS — Model metadata'sı container içindeki çakışma marker'ına üstün geliyor.
- PASS — Video child 0; period offset adjustment ve duration clipping kapalı.
- PASS — External track yokken video source doğrudan korunuyor.
- PASS — Subtitle refresh sonrası external stabil ID restore ve embedded fallback korunuyor.
- PASS — Media3 ile hizalanmış terminal/duplicate external load error fallback, transient retry'da track korunması ve stale/release guard (`ExternalAudioFailurePolicyTest`, 5 test).
- PASS — Late-arrival session guard'ları: pre-gate bekletme/tek seferlik flush, duplicate bastırma, stale generation/content identity reddi, release invalidation, route/addon merge önceliği (`ExternalAudioAddonSessionTest`, 10 test).
- PASS — Debug network log URL kırmızılama (`NetworkLoggingSanitizationTest`, 2 test).
- PASS — Stream context paylaşımı: null context legacy endpoint'i birebir korur; 4 alan encoded eklenir; addon base query korunur; boş alanlar atlanır; dejenere base query'lerde (`?debug`, çıplak `?`) double-`?` oluşmaz; non-ASCII filename UTF-8 percent-encode (`ExternalAudioRepositoryImplTest`, 20 test).
- PASS — Mevcut `PlayerMediaSourceFactoryTest` regresyon testi (13 test).
- Historical PASS — Task 6 hedefli regresyon koşusu (bu workspace): 5 sınıfta 32 test, 0 failure.
- Historical PASS — `:app:assembleFullDebug` (package refactor'ından önce doğrulandı): 5 ABI APK'sı üretildi (arm64-v8a, armeabi-v7a, x86, x86_64, universal). Repository'nin beklediği signing config için workspace dışında (`%LOCALAPPDATA%/Temp`) throwaway test keystore kullanıldı. Not: packaging worker'ı varsayılan 4 GB heap'te `OutOfMemoryError` verir; `-Dorg.gradle.jvmargs=-Xmx8192m -XX:MaxMetaspaceSize=1536m` ile çözüldü (tracked dosyalar değişmedi).
- Historical PASS — `:app:testFullDebugUnitTest` repository-wide (package refactor'ından önce ölçüldü): 1031 test, 13 failure, 1 skipped. Başarısız sınıflar feature diff'i dışındaki aynı 10 baseline sınıftır (`LocalhostZeroCopyDataSourceTest`, `DefaultAllocatorTest`, `DolbyVisionBaseLayerPolicyTest`, `FrameRateUtilsMkvSparseTracksTest`, `MatroskaAfrProbeTest`, `CollectionsDataStoreSourceMigrationTest`, `TraktAuthServiceTest`, `SimklMutationReconciliationTest`, `ContinueWatchingAiringRulesTest`, `NuvioExoPlayerPerformanceHelperTest`); hiçbir ExternalAudio/addon sınıfı başarısız değildir. Bu baseline, external-audio hedefli test sonuçlarından ayrı tutulmalıdır.

### Cihaz / gerçek medya doğrulaması

Aşağıdaki cihaz sonuçları önceki feature doğrulamasından korunmuştur; bu refactor sırasında yeniden çalıştırılmadı.

- Historical PASS — Türkçe dublaj track'i menüde göründü ve gerçek ses verdi (cihaz testi, test.local.audio addon + yerel server, M4A progressive).
- Historical PASS — External audio seçiliyken ileri/geri seek: ses dosyası doğru bayt ofisine atlıyor (`movie-tr.m4a pos=...` log'u ile doğrulandı).
- Historical PASS — Late-arrival: `?delay=12` addon ile film başladıktan sonra gelen track listesi oynatma bozulmadan menüye eklendi.
- NOT TESTED — Yalnız video playback (external audio tamamen devre dışıyken A/B karşılaştırması).
- NOT TESTED — Debrid MKV ve embedded English audio (upstream kaynakla uçtan uca).
- NOT TESTED — Embedded/external arasında tekrar tekrar geçiş.
- NOT TESTED — Pause/resume ve app exit/resume (seek testleri kısmen yapıldı; exit/resume ayrıca doğrulanmadı).
- NOT TESTED — Embedded subtitle, addon subtitle ve local/corrected SRT geçişleri (external audio aktifken kombinasyon halinde).
- NOT TESTED — External server bağlantısı oynatma sırasında kesildiğinde gerçek cihaz fallback'i (terminal fallback bir kez gözlemlendi: `InvalidResponseCodeException` sonrası video devam etti).
- NOT TESTED — Duration/seekbar ve Trakt scrobble/progress uçtan uca.
- NOT TESTED — HDR ve Dolby Vision içeriklerinin cihaz üzerindeki video output'u.
- NOT TESTED — Subtitle addon'una 5 dk gecikmeli cevap (yalnız audio hattı cihazda doğrulandı).

Bu maddeler emulator/Android TV cihazı ve uygun fixture medya/server ile release öncesi çalıştırılmalıdır. Otomatik testler mimari kontratları doğrular; gerçek decoder, ağ ve A/V çıktısının yerine geçmez.

## 11. Upstream güncelleme rehberi

Bu checkout'ta remote düzeni şu şekilde kuruludur:

- `upstream` fetch URL'si: `https://github.com/NuvioMedia/NuvioTV.git` (resmi Nuvio, yalnız fetch için; push URL'si kasıtlı olarak `DISABLED`).
- `origin`: `https://github.com/yarraklar/NuvioTV-Audio.git` (kullanıcının private custom repository'si).
- Custom branch: `feature/external-audio-poc`.
- `dev` branch'i resmi `upstream/dev`'i izler; custom branch upstream'e push edilmez.

2026-08-29 kontrolünde GitHub hesabı `yarraklar` olarak doğrulandı; repository private olarak oluşturuldu ve `feature/external-audio-poc` branch'i normal push ile `origin`a gönderildi. Repository'nin default branch'i `feature/external-audio-poc` olarak ayarlandı. Başlangıç amacıyla oluşturulan `main` branch'indeki `r` commit'i local history'ye çekilmedi, custom branch ile merge edilmedi ve silinmedi.

Başka bir clone'da resmi remote yanlışlıkla `origin` adıyla geldiyse, URL'yi doğruladıktan sonra bir kez:

```bash
git remote rename origin upstream
git remote add origin https://github.com/yarraklar/NuvioTV-Audio.git
git remote set-url --push upstream DISABLED
git push -u origin feature/external-audio-poc
```

Anlamları:

- `upstream`: resmi `NuvioMedia/NuvioTV` repository'si; bu remote'a hiçbir workflow push etmez.
- `origin`: yalnız private `yarraklar/NuvioTV-Audio` repository'si.

### Manuel/local bakım

Önce çalışma ağacını ve remote'ları kontrol edin. Uncommitted kullanıcı değişiklikleri varsa onları açıkça commit/stash etmeden update başlatmayın; `reset --hard`, `clean -fd` veya kontrolsüz checkout kullanmayın.

History rewrite kabul ediliyorsa:

```bash
git fetch upstream dev
git switch feature/external-audio-poc
git rebase upstream/dev
```

Conflict olursa dosyayı düzenleyin, sonra:

```bash
git add <resolved-files>
git rebase --continue
```

Güvenli iptal:

```bash
git rebase --abort
```

Paylaşılan custom branch'te history rewrite istemiyorsanız merge tabanlı yöntem kullanın:

```bash
git fetch upstream dev
git switch feature/external-audio-poc
git merge --no-edit --no-ff upstream/dev
```

Conflict çözümü her iki yöntemde de insan incelemesi gerektirir; özellikle player lifecycle, Media3 composition, subtitle preservation ve timeout/secret sanitization invariant'larını kontrol edin. Rebase sonrası yalnız gerçekten history rewrite yapıldıysa:

```bash
git push --force-with-lease origin feature/external-audio-poc
```

`--force-with-lease`, uzaktaki beklenmeyen yeni commit'i ezmemek için düz `--force` yerine kullanılmalıdır.

Merge sonrası normal push yeterlidir:

```bash
git push origin feature/external-audio-poc
```

Temiz bir upstream branch üzerine özelliği yeniden taşımak isterseniz alternatif:

```bash
git fetch upstream
git switch -c feature/external-audio-poc-clean upstream/dev
git cherry-pick 581eab70e^..feature/external-audio-poc
```

Normal bakım için mevcut feature branch'i rebase etmek daha az işlem ve daha kolay test karşılaştırması sağlar. Ayrı `patches/` kopyası tutulmaz; Git commit'leri zaten uygulanabilir ve denetlenebilir patch geçmişidir.

### GitHub Actions otomatik kontrol

`.github/workflows/upstream-sync.yml` her 6 saatte bir ve `workflow_dispatch` ile çalışır. Önce `origin/feature/external-audio-poc` ile `upstream/dev`'i fetch eder; yeni upstream commit'i yoksa temiz çıkar. Güncelleme varsa `sync/upstream-dev` branch'ini oluşturur veya mevcut branch'i günceller, custom branch'i ve `upstream/dev`'i history rewrite yapmadan `--no-ff` merge eder ve yalnız bu sync branch'ini `origin`a normal push eder. Custom branch'e doğrudan merge/push yapılmaz.

Çakışmada workflow fail olur, conflict dosyalarını job summary'ye yazar ve `ours`/`theirs`/otomatik çözüm uygulamaz. Conflict yoksa aynı workflow targeted test + Full Debug APK preflight çalıştırır ve `feature/external-audio-poc` hedefli mevcut sync PR'ını günceller veya açar. Kullanıcı review edip PR'ı kendisi merge eder.

PR oluşturma için workflow permissions'ı `contents: write` ve `pull-requests: write` olarak açıkça tanımlıdır. Repository ayarlarında Actions'ın pull request oluşturmasına izin verilmiyorsa `Settings → Actions → General` altındaki ilgili repository policy'si etkinleştirilmelidir.

### GitHub Actions workflow'ları
> **Actions storage notu (2026-09-02):** PR ve upstream-sync doğrulamalarında yalnız universal APK artifact'i tutulur ve retention 1 gündür. TV release workflow'u 5 APK'yı GitHub Release assets olarak yayımlar fakat ayrıca Actions artifact backup oluşturmaz. Bu ayrım, 0.5 GB Actions storage kotasının tek build ile dolmasını önlemek içindir.


- `.github/workflows/pr-full-debug-build.yml`: `dev` veya custom branch hedefli `pull_request` ve `workflow_dispatch` event'lerinde çalışır; custom branch'e doğrudan `push` artık bu workflow'u tetiklemez. `sync/upstream-dev` kaynaklı internal upstream-sync PR'larında job özellikle skip edilir; çünkü `upstream-sync.yml` aynı sync branch'inde targeted test + Full Debug APK preflight'i zaten çalıştırır. Böylece hem sync PR açılışında hem de sync PR merge'i sonrası custom branch push'unda gereksiz APK derlemesi oluşmaz; normal feature PR'ları ve manual build doğrulaması korunur. Temurin JDK 17 + Gradle cache kullanır, `:app:assembleFullDebug --no-daemon --max-workers=1` çalıştırır ve runner kaynaklarını loglar. Dört stabil signing secret'ı eksiksizse private stabil keystore'u `$RUNNER_TEMP` altında decode edip update-edilebilir APK üretir; secret'lar eksikse yalnız CI doğrulaması için run-başı geçici key'e fail-safe fallback yapar. Checkout credentials post-job cleanup'a kadar tutulur; bunun nedeni upstream history'de `libmpv-android` gitlink'i varken eşleşen `.gitmodules` kaydının bulunmaması ve checkout action'ın erken auth cleanup sırasında `git submodule foreach` ile fail etmesidir. Actions storage tüketimini sınırlamak için yalnız universal APK artifact'i yüklenir ve 1 gün tutulur. `contents: read` yeterlidir.
- `.github/workflows/upstream-sync.yml`: schedule + `workflow_dispatch`; `upstream/dev` kontrolü, ayrı sync branch'i, conflict fail-closed davranışı, targeted external-audio + updater testleri, kaynak-sınırlı `:app:assembleFullDebug`, APK artifact'i ve sync PR otomasyonunu yürütür. Test ve APK build adımları aynı runner-safe Gradle sınırlarını kullanır (`-Xmx5g`, metaspace 1 GiB, tek worker, `--no-daemon`) ve 60 saniyelik bellek telemetrisi yazar; bu, test daemon'ı ile ikinci APK-build daemon'ının aynı 8 GiB runner'da üst üste binmesini önlemek içindir. Dört stabil signing secret'ı eksiksizse sync APK'sını private stabil key ile imzalar; secret'lar eksikse yalnız CI doğrulaması için geçici key'e fallback eder. Actions storage tüketimini sınırlamak için build sonrası yalnız universal APK artifact'i yüklenir ve 1 gün tutulur; artifact upload hatası preflight build/test sonucunu maskelemez. Böylece başarılı sync artifact'i merge öncesi TV'deki mevcut custom kurulumun üstüne test update'i olarak kurulabilir. `contents: write` + `pull-requests: write` gerekir.
- `.github/workflows/tv-apk-release.yml`: manual `workflow_dispatch` ile stabil signing key + `LOCAL_PROPERTIES_BASE64` zorunlu olacak şekilde `:app:assembleFullDebug` üretir; APK'ları `NuvioTV-Audio-arm64-v8a.apk`, `NuvioTV-Audio-armeabi-v7a.apk`, `NuvioTV-Audio-x86.apk`, `NuvioTV-Audio-x86_64.apk` ve `NuvioTV-Audio-universal.apk` olarak yeniden adlandırır ve bunları doğrudan GitHub Release asset'leri olarak yayımlar. Aynı APK'ların ikinci bir Actions artifact backup kopyası artık oluşturulmaz; böylece release başına yüzlerce MB Actions storage kotası tüketilmez. Release oluşturulmadan önce `NuvioMedia/NuvioTV` içindeki aynı `versionName` tag'ine ait resmi GitHub Release body çekilir ve bizim release notes dosyasına kopyalanır; resmi release henüz yoksa workflow fail etmez, upstream-development fallback notu yazar. En alta `NuvioTV Audio` altında custom external-audio entegrasyonunun korunduğunu belirten kısa bir not eklenir. Böylece updater'ın Markdown release-notes ekranı bu body'yi okuyabildiği akışlarda Nuvio'nun resmi changelog'u gösterilebilir. Tag verilmezse semver-dostu bir custom tag üretilir: prerelease sürümlerde `v<version>.custom.<run>` (ör. `v0.8.10-beta.custom.5`), stabil sürümlerde `v<version>-custom.<run>`; release yine `Latest` olarak işaretlenir. TV'de en kolay genel seçim universal APK'dır.
- `.github/workflows/android-release.yml`: upstream'ten gelen mevcut manual `workflow_dispatch` release akışıdır (`dry-run`/`draft`/`publish`). `:app:assembleFullRelease` ve upstream version-bump/release-note kurallarını kullanır. Kişisel TV APK dağıtımı için custom `tv-apk-release.yml` tercih edilir; böylece upstream release mekanizması gereksiz yere değiştirilmez.

Private repository GitHub Release asset'leri anonim olarak indirilemez; TV tarayıcısında private repo erişimi için GitHub oturumu gerekir. Kaynağı private tutarken public, kimlik doğrulamasız sabit APK URL'si sağlanmaz.

### Signing

Stabil application update zinciri yalnız GitHub Secrets üzerinden yürütülür. Kullanılan secret isimleri: `NUVIO_RELEASE_KEYSTORE_BASE64`, `NUVIO_RELEASE_STORE_PASSWORD`, `NUVIO_RELEASE_KEY_ALIAS`, `NUVIO_RELEASE_KEY_PASSWORD`. Build-time app yapılandırması ayrıca `LOCAL_PROPERTIES_BASE64` ve isteğe bağlı `LOCAL_DEV_PROPERTIES_BASE64` ile sağlanır.

`pr-full-debug-build.yml`, dört signing secret'ı eksiksiz olduğunda stabil key ile installable/updateable Full Debug APK üretir; herhangi biri eksikse geçici CI key'e döner ve bu APK mevcut stabil kurulumun üstüne update olarak kurulamaz. `tv-apk-release.yml` ise fallback yapmaz: stabil signing secret'ları ve `LOCAL_PROPERTIES_BASE64` eksikse release'i fail-closed durdurur.

Keystore runner'da yalnız `$RUNNER_TEMP` altına decode edilir; JKS, parola veya token repository'ye commit edilmez. `local.properties` ve `nuviotv.jks` `.gitignore` kapsamındadır.

## 12. Conflict risk haritası

HIGH:

- `PlayerRuntimeControllerInitialization.kt`: üç lifecycle hook'u (`prepare`, background query, first-playable gate) ve Media3 listener/rebuild akışı aynı dosyada; upstream initialization değişiklikleri late-arrival semantiğini bozabilir.
- `PlayerRuntimeControllerTrackSelection.kt` ve `PlayerRuntimeControllerTracks.kt`: normal audio menu, stable external metadata ID, `TrackSelectionOverride` ve subtitle-refresh restore burada kesişir.

MEDIUM:

- `PlayerMediaSourceFactory.kt`: upstream-owned dosyada artık yalnız custom `composeExternalAudioSources(...)` çağrısı ve callback/policy sınırı kaldı; source/cache/subtitle/audio-delay imzası değişirse hook yeniden bağlanmalıdır.
- `PlayerRuntimeController.kt`: fork-owned state yerine tek `ExternalAudioPlayerIntegration` property initialization'ı var; controller constructor/initialization değişiklikleri bu bağlanmayı etkileyebilir.
- `PlayerRuntimeControllerLifecycle.kt` ve `PlayerRuntimeControllerStreams.kt`: sırasıyla tek release ve stream-reset hook'u içerir; küçük ama lifecycle-critical entegrasyonlardır.
- `Screen.kt`, `PlayerNavigationArgs.kt` ve `NuvioNavHost.kt`: navigation route/arg şeması değişirse external track taşıma hattı uyarlanmalıdır.
- `PlayerViewModel.kt`, `RepositoryModule.kt` ve `AddonApi.kt`: DI/API sınırında tekil external repository/DTO bağlarıdır.
- `NetworkModule.kt`: `sanitizeHttpLogMessage`, `@Named("audioAddon")` ve `@Named("subtitleAddon")` client zincirleri privacy ve 300/330 sn timeout invariant'ları için korunmalıdır.
- `SubtitleRepositoryImpl.kt` ve `StreamScreenViewModel.kt`: subtitle mimarisine dokunulmaz; yalnız named client, uzun player timeout ve external-player 20 sn legacy sınırı upstream değişimlerinde kontrol edilir.
- `PlayerUiState.kt`: `externalAudioTrackId` UI/persistence sözleşmesinin parçasıdır.

LOW:

- `app/src/main/java/com/nuvio/tv/custom/externalaudio/**` altındaki model, addon, session, failure ve Media3 implementation dosyaları ile bunların testleri: upstream ile aynı dosyalarda metinsel conflict yüzeyi yoktur. `ExternalAudioMediaSource.kt` için Media3 API/bytecode uyumluluğu ayrıca kontrol edilmelidir; bu bir upstream merge conflict'i değil API compatibility riskidir.
- `docs/CUSTOM_EXTERNAL_MEDIA_GUIDE.md` ve workflow dosyaları: upstream kaynakta aynı dosyalar değişmedikçe conflict riski düşüktür; workflow branch/secret adları yine review edilmelidir.

Conflict çözümünde korunması gereken invariant'lar: video child 0, subtitle configuration listesi korunmuş, audio delay birleşimden sonra bir kez uygulanmış, external stabil ID metadata tabanlı ve source generation guard aktif.

## 13. Troubleshooting

External audio menüde görünmüyor:

- Route'a listenin gerçekten verildiğini ve `id/url/label` alanlarının boş olmadığını kontrol edin.
- URL'nin HLS/DASH manifest değil, doğrudan progressive ses dosyası olduğunu kontrol edin.
- Media3 extractor'ın container/codec'i desteklediğini doğrulayın.
- `adb logcat -s ExternalAudio` çıktısını inceleyin.

Yanlış track seçiliyor veya seçim reload sonrası kayboluyor:

- Her track'in stabil ve benzersiz `ExternalAudioTrack.id` değerine sahip olduğunu kontrol edin.
- ID'yi URL'deki geçici token'dan üretmeyin.
- `Format.id`/`TrackGroup.id` içindeki `0:`/`1:` prefix'lerini uygulama kimliği olarak kullanmayın.

External bağlantı kesiliyor:

- Logcat'te `External audio load failed; rebuilding without track id=... host=... reason=...` mesajını arayın.
- Transient hatalarda track bilinçli olarak korunur ve Media3 retry eder; fallback yalnız terminal kararından sonra bir kez tetiklenir. Retry sırasında `rebuilding` log'u görmemek normaldir.
- Başarılı recomposition'da `External audio sources recomposed at positionMs=...`, recomposition kendisi başarısız olursa `Failed to recompose external audio sources reason=...` görülür.
- Header/token süresi, TLS sertifikası, Android network security ve server range desteğini kontrol edin.

Late-arrival external audio menüde sonradan görünmüyor:

- İlk oynatılabilir kareden önce gelen sonuçlar bilinçli olarak bekletilir; kare açıldıktan sonra uygulanır (`External audio sources recomposed ...` log'unu arayın).
- Addon manifestinde `audio` resource'u ve type/idPrefix eşleşmesini doğrulayın; discovery boşsa video-only açılır, bu bir crash değil.
- Aynı content için yeni generation açıldıysa (episode/stream değişimi) eski token'ın sonuçları bilinçli olarak yok sayılır.

Gecikmeli addon 5 dakikadan uzun sürerse:

- Addon-başı bekleme penceresi 300 saniyedir (`ExternalAudioAddons.PER_ADDON_TIMEOUT_MS`); bunu aşan cevap sessizce düşer ve o addon boş liste sayılır. Daha uzun sync süreleri için sabit + `NetworkModule` read timeout'u birlikte artırılmalıdır.
- Sunucu log'unda isteğin hiç gelmemesi DNS/LAN/duvar sorunudur; gelip cevapsız kalması normal gecikmedir.

Ses/altyazı addon'u her zaman anında cevap veriyorsa ama track hiç düşmüyorsa:

- Nadir durum: injection noktasındaki `@Named("audioAddon")`/`@Named("subtitleAddon")` niteleyicisi kaybolmuş olabilir; Dagger o zaman 60 sn'lik paylaşılan client'ı bağlar ve uzun pencere etkisiz kalır (sessiz bozulma). `custom/externalaudio/addon/ExternalAudioRepositoryImpl.kt` ve `data/repository/SubtitleRepositoryImpl.kt` constructor'larını kontrol edin; satır numarasına bağlı kalmayın.
- OkHttp `SocketTimeoutException after 60000ms` log'u bu senaryonun işaretidir.

Harici oynatıcıda (MX Player vb.) altyazı çok bekliyor:

- Bu yol kasıtlı olarak 20 sn ile sınırlandırılmıştır (`fetchSubtitlesForExternalPlayer` içindeki `withTimeoutOrNull(20_000L)`); oynatıcı başlatmadan önce blokladığı için uzun pencereye alınmadı.

Ses offsetli veya drift ediyor:

- Bu player tarafında düzeltilmez. External dosyayı video timeline'ına göre server/pre-processing katmanında yeniden hazırlayın.

Video süresi beklenmedik:

- Video kaynağının birleşimde ilk child olduğunu ve `clipDurations=false` kaldığını kontrol edin.
- Vendored Media3 yükseltildiyse `ExternalAudioCompositionTest` sonucunu ve yeni bytecode/API davranışını yeniden inceleyin.

Subtitle reload external sesi kaldırıyor:

- Tüm `PlayerMediaSourceFactory.create(...)` rebuild çağrılarının `activeExternalAudioTracks()` ve `nextExternalAudioLoadErrorHandler()` geçirdiğini kontrol edin.

Local debug APK `nuviotv.jks not found` ile derlenmiyor:

- Bu repository'nin `debug` build type'ı da `release` signing config'ini kullanır.
- Production anahtarını repository'ye kopyalamayın veya commit etmeyin.
- Lokal throwaway keystore için yalnız ilgili komuta `NUVIO_RELEASE_STORE_FILE`, `NUVIO_RELEASE_KEY_ALIAS`, `NUVIO_RELEASE_KEY_PASSWORD` ve `NUVIO_RELEASE_STORE_PASSWORD` environment değerleri verilebilir.
- Paylaşılacak/release APK için proje sahibinin gerçek ve güvenli signing sürecini kullanın.

## 14. Rollback / devre dışı bırakma

Runtime'da özelliği devre dışı bırakmanın en güvenli yolu `externalAudioTracks = emptyList()` vermektir. Bu durumda factory mevcut video source'u aynen kullanır ve `MergingMediaSource` oluşturmaz.

Feature branch'teki değişiklikleri upstream'den ayırmak için `dev` branch'ine geçilebilir:

```bash
git switch dev
```

Paylaşılmış bir branch'te tek commit geri almak gerekiyorsa history rewrite yerine `git revert <commit>` tercih edin. Birbirine bağlı feature commit'lerini ters sırada revert edin ve her adımda test çalıştırın. Kullanıcı değişikliklerini silen `git reset --hard` bu rehberde önerilmez.

## 15. Git geçmişi

Önemli feature commit'leri, bağımlılık sırasıyla:

- `581eab70e` — `feat(player): add stable external audio track identity`
- `304f7062c` — `feat(player): merge external audio with Media3 source`
- `8f5fcadae` — `feat(player): preserve external audio across source refreshes`
- `e4a60958d` — `fix(player): harden external audio failure fallback`
- `72338af2d` — `docs(player): document external media fork`

Audio addon / late-arrival çalışması (2026-08-25 tasarım + plan + 8 task):

- `83e523ab6` — `docs: design late-arriving external audio addons`
- `bbc04309d` — `docs: keep subtitle lifecycle out of audio addon design`
- `9b21d5674` — `docs: plan external audio addon implementation`
- `8d3a8a67f` — `fix(player): make external audio language optional`
- `26ced901d` — `test(player): enforce optional external audio defaults`
- `af368609c` — `fix(player): align external audio fallback with Media3 retries`
- `97bcfedea` — `feat(addons): map external audio addon responses`
- `68b38dae7` — `feat(addons): query external audio resources in background`
- `0aba0dd0b` — `fix(addons): harden external audio discovery delivery`
- `66d458591` — `feat(player): guard late external audio arrivals`
- `fab1d773b` — `test(player): strengthen external audio session guards`
- `cdbf18f91` — `feat(player): add late arriving external audio tracks`

Stream-context paylaşımı + çok dakikalı late-arrival (2026-08-26):

- `f06d1b7b1` — `feat(addons): opt-in stream context sharing for audio addons`
- `c7ff9e515` — `fix(addons): harden stream context sharing per review`
- `bd5fa157b` — `feat(addons): allow multi-minute late arrival for audio addons`
- `ea2d9e823` — `fix(addons): qualify audio Api injection with audioAddon name`
- `a2eacb5b9` — `refactor(addons): single source for audio client read timeout`
- `20f16c2b8` — `feat(subtitles): allow multi-minute late arrival for subtitle addons`
- `f268c6c00` — `fix(subtitles): cap external-player subtitle wait at legacy 20s`

External-audio upstream-friendly refactor + GitHub CI (2026-08-29):

- `5daac2653` — `refactor(external-audio): isolate fork-owned implementation`
- `01c43921b` — `test(external-audio): move coverage under custom package`
- `ef9e5a72b` — `ci: add APK build and safe upstream sync workflows`
- `0094df5b4` — `ci: make debug signing setup noninteractive`
- `91cb5cb77` — `docs: update private fork maintenance guide`
- `a1e389e5a` — `ci: randomize temporary debug signing credentials`
- `0befc161c` — `docs: record private fork publication`
- `063f6c596` — `ci: make upstream sync workflow discoverable`
- `c37a97da5` — `docs: record private fork publication hash`
- `fa60414f0` — `docs: record workflow discovery verification [skip ci]`
- `eeb3ae42e` — `ci: stabilize full debug build runner usage`
- `620f2903c` — `ci: align upstream sync build resource limits`
- `0c2cd8a4c` — `ci: prefer stable signing for installable debug APKs`
- `c2365ed0c` — `ci: add stable-signed TV APK release workflow`
- `d1054af49` — `ci: avoid checkout auth cleanup submodule failure`
- `75249e495` — `ci: keep checkout credentials through build`
- `01f930724` — `ci: use stable signing for upstream sync APKs`
- `4fa02937f` — `ci: constrain upstream sync Gradle resource usage`
- `1d0f4e0f2` — `ci: skip duplicate upstream sync PR build [skip ci]`
- `155264f19` — `ci: stop full debug build on custom branch pushes [skip ci]`
- `7553c33d2` — `ci: mirror official Nuvio notes into TV releases [skip ci]`
- `9e56075fb` — `ci: make TV release summaries shell-safe [skip ci]`
- `e2bc36a0c` — `ci: let TV release continue when artifact backup is unavailable [skip ci]`
- `050f07dcb` — `ci: reduce upstream sync artifact storage [skip ci]`
- `1ad52aab0` — `ci: stop duplicating TV releases as Actions artifacts [skip ci]`
- `cb84e2096` — `ci: keep only short-lived universal PR artifacts [skip ci]`

Bu küçük ve sıralı commit yapısı upstream rebase, review, cherry-pick ve gerektiğinde kontrollü rollback için korunmalıdır.
