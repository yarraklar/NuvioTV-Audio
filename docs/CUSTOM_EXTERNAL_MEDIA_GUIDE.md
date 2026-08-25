# NuvioTV External Media Fork Rehberi

Bu belge, bu forkta Media3/ExoPlayer için eklenen external audio desteğinin bakım ve doğrulama rehberidir. Amaç upstream davranışını korurken, sunucu tarafından video zaman çizelgesine önceden hazırlanmış doğrudan ses dosyalarını oynatıcıdaki normal ses seçimine eklemektir.

## 1. Amaç ve kapsam

Desteklenen akış:

- Video, oynatmanın ana kaynağı ve ana zaman çizelgesidir.
- Enabled ve manifestinde `audio` resource'u ilan eden addon'lar, canonical content type ve video ID ile arka planda paralel sorgulanır.
- Addon sonuçları tamamlandıkça kurulum sırası korunarak yayınlanabilir; tek addon hatası diğer sonuçları engellemez.
- Sıfır veya daha fazla external audio track, Media3 ile video kaynağına eklenir.
- External track normal ses menüsünde embedded track'lerle birlikte görünür ve mevcut `TrackSelectionOverride` yolu ile seçilir.
- External kaynağın yüklenmesi kalıcı olarak başarısız olursa yalnızca o track çıkarılır; video, embedded track'ler, subtitle konfigürasyonları, konum ve play/pause durumu korunarak kaynak yeniden kurulur.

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
        | List<ExternalAudioTrack> (JSON navigation argument)
        v
Screen.Player.createRoute / PlayerNavigationArgs
        |
        v
PlayerRuntimeController
        |
        | active tracks + generation-protected error callback
        v
PlayerMediaSourceFactory
        |
        +-- video MediaSource (child 0, master timeline)
        |     +-- existing embedded audio/subtitle tracks
        |     +-- existing MediaItem.SubtitleConfiguration list
        |
        +-- external ProgressiveMediaSource (child 1..n)
              +-- independent URL and HTTP headers
              +-- extractor tags audio Format.metadata with stable model id
        |
        v
MergingMediaSource(adjustPeriodTimeOffsets=false, clipDurations=false)
        |
        v
ExoPlayer track discovery -> existing audio menu -> TrackSelectionOverride
```

`MergingMediaSource` yalnızca external track varsa oluşturulur. External liste boşsa mevcut video `MediaSource` nesnesi doğrudan döndürülür.

## 3. Değişen ve eklenen dosyalar

### Eklenen üretim dosyaları

- `app/src/main/java/com/nuvio/tv/domain/model/ExternalAudioTrack.kt`: `ExternalAudioTrack` kontratını ve navigation için fail-closed JSON encode/decode yardımcılarını içerir. Boş `id`, `url` veya `label` kayıtları elenir; aynı ID bir kez kabul edilir.
- `app/src/main/java/com/nuvio/tv/domain/repository/ExternalAudioRepository.kt`: yalnız content type, canonical video ID ve opsiyonel progressive callback alan addon discovery kontratıdır.
- `app/src/main/java/com/nuvio/tv/data/remote/dto/ExternalAudioResponseDto.kt`: addon `audios` response listesini toleranslı biçimde taşır.
- `app/src/main/java/com/nuvio/tv/data/mapper/ExternalAudioMapper.kt`: geçerli audio kayıtlarını addon-namespaced stabil ID'li `ExternalAudioTrack` listesine map eder.
- `app/src/main/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImpl.kt`: enabled/uyumlu audio addon'larını 20 saniyelik addon-başı timeout ve supervisor izolasyonuyla paralel sorgular; progressive ve final listelerde kurulum sırasını korur.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioFormatMetadata.kt`: stabil model ID'sini `NUVIO_EXTERNAL_AUDIO_ID` metadata anahtarıyla Media3 `Format` nesnesine yazar ve okur. Media3 internal `Format.id` biçiminden bağımsızdır.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioMediaSource.kt`: video-first `MergingMediaSource` bileşimini, external audio formatlarını etiketleyen extractor wrapper'larını ve tek-seferlik load error reporter'ı içerir.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerExternalAudio.kt`: aktif/başarısız track yönetimi, stale callback generation guard ve başarısız track'i çıkararak aynı konumda rebuild fallback'ini içerir.

### Değişen üretim dosyaları

- `app/src/main/java/com/nuvio/tv/ui/navigation/Screen.kt`: `Player.createRoute` için opsiyonel `externalAudioTracks` parametresi ekler ve listeyi URL-encoded JSON olarak taşır.
- `app/src/main/java/com/nuvio/tv/data/remote/api/AddonApi.kt`: tek URL argümanlı external audio Retrofit sınırını tanımlar.
- `app/src/main/java/com/nuvio/tv/core/di/RepositoryModule.kt`: external audio repository Hilt binding'ini içerir.
- `app/src/main/java/com/nuvio/tv/ui/navigation/NuvioNavHost.kt`: opsiyonel navigation argümanını bildirir.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerNavigationArgs.kt`: external audio JSON listesini güvenli biçimde decode eder.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt`: mevcut video/subtitle/cache/performance hattını korur; her external track için bağımsız progressive kaynak kurar, kaynakları birleştirir ve mevcut audio-delay wrapper'ını birleşimden sonra bir kez uygular.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeController.kt`: mevcut external listeyi, başarısız ID kümesini, generation guard'ı ve subtitle refresh sırasında stabil audio kimliğini tutar.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerInitialization.kt`: ilk ExoPlayer kaynak kurulumuna external listeyi ve error callback'i geçirir.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerLifecycle.kt`: player release sırasında eski load callback'lerini geçersiz kılar.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerStreams.kt`: stream rebuild yolunda external kaynakları korur; ana stream değiştiğinde önceki stream'e ait external listeyi temizler.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerTrackSelection.kt`: subtitle kaynak yenilemesinde seçili external audio'nun stabil ID'sini yakalar ve yeni birleşime external track'leri yeniden ekler.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerTracks.kt`: Media3 track'lerini modele eşler; external için `ExternalAudioTrack.id`, embedded için mevcut `Format.id` davranışını kullanır.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerUiState.kt`: audio track UI modeline opsiyonel `externalAudioTrackId` ekler.
- `README.md`: bu bakım rehberine kısa yönlendirme ekler.

MPV controller dosyaları, Trakt/resume/progress kodu ve HDR/Dolby Vision video hattı değiştirilmemiştir.

### Eklenen test dosyaları

- `app/src/test/java/com/nuvio/tv/domain/model/ExternalAudioTrackJsonTest.kt`: round-trip, bozuk JSON ve doğrulama davranışını test eder.
- `app/src/test/java/com/nuvio/tv/data/mapper/ExternalAudioMapperTest.kt`: response doğrulama, fail-closed mapping ve addon-namespaced ID davranışını test eder.
- `app/src/test/java/com/nuvio/tv/data/mapper/AddonMapperAudioResourceTest.kt`: mevcut manifest mapper'ın `audio` resource ve prefix bilgisini değiştirmeden koruduğunu karakterize eder.
- `app/src/test/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImplTest.kt`: discovery filtrelerini, endpoint üretimini, gerçek concurrency gate'lerini, hata izolasyonunu ve progressive/final sıralamayı test eder.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioCompositionTest.kt`: video-first sırasını, `adjustPeriodTimeOffsets=false`, `clipDurations=false` ve external-yok fast path'ini doğrular. Vendored API davranışındaki değişiklikleri erken yakalamak için Media3 private alanlarını reflection ile kontrol eden bilinçli bir compatibility tripwire'dır.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioFormatMetadataTest.kt`: stabil kimliğin Media3 ID rewrite sonrasında kaldığını ve model metadata'sının container içinden gelen sahte aynı anahtara üstün geldiğini doğrular.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/PendingAudioSelectionMatcherTest.kt`: aynı label/language değerlerine rağmen stabil ID eşleşmesini ve embedded fallback davranışını test eder.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioFailurePolicyTest.kt`: terminal/duplicate hata fallback'ini, stale generation ve release invalidation davranışını test eder.

## 4. Önemli semboller

- `ExternalAudioTrack`: dış kontrat modeli.
- `encodeExternalAudioTracks` / `decodeExternalAudioTracks`: navigation taşıma formatı.
- `EXTERNAL_AUDIO_ID_METADATA_KEY`: stabil metadata anahtarı (`NUVIO_EXTERNAL_AUDIO_ID`).
- `Format.withExternalAudioTrackMetadata`: external track ID, label ve language değerlerini audio formatına yazar.
- `Format.externalAudioTrackId`: stabil ID'yi metadata'dan okur.
- `composeExternalAudioSources`: video-first Media3 birleşimini kurar.
- `ExternalAudioExtractorsFactory`: yalnızca external kaynağın audio formatlarını etiketler.
- `ExternalAudioLoadErrorReporter`: ilk load hatasını bir kez raporlar.
- `ExternalAudioLoadErrorGenerationGuard`: eski/release edilmiş source callback'lerinin yeni playback'i bozmasını engeller.
- `activeExternalAudioTracks`: başarısız track'leri filtreler.
- `handleExternalAudioLoadError`: konum ve playback durumunu koruyan fallback rebuild'i yapar.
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

Embedded audio track'leri mevcut Media3 `Format.id` ve UI yolunu kullanmaya devam eder. External seçim de mevcut flattened track group ve `TrackSelectionOverride` mekanizmasını kullanır; yalnızca ses seçmek için player prepare edilmez veya konum sıfırlanmaz.

## 6. Subtitle davranışı

- Embedded subtitle'lar video kaynağının track'leri olarak kalır.
- Stremio addon subtitle hot-sidecar hattı değiştirilmemiştir.
- Local/corrected SRT, yeni bir subtitle sistemi eklemek yerine mevcut addon subtitle pipeline'ına verilmelidir.
- Mevcut `MediaItem.SubtitleConfiguration` listesi ilk kurulumda olduğu gibi korunur.
- Legacy subtitle reload bir MediaSource rebuild gerektirdiğinde external audio listesi tekrar bileşime eklenir.
- Reload öncesi seçili external audio stabil ID ile geri yüklenir; embedded audio için mevcut name/language fallback davranışı korunur.
- Existing subtitle persistence, selected subtitle ve subtitle UI davranışına müdahale edilmemiştir.

## 7. Addon discovery / local server / player kontratı

Uyumlu bir addon manifesti `audio` resource'u ilan etmelidir. Resource type listesi ve önce resource-level, yoksa top-level `idPrefixes` video ID ile eşleşmelidir. Uygulama içindeki `tv` type'ı endpoint için `series` olarak canonicalize edilir.

Repository yalnız aşağıdaki endpoint'i üretir:

```text
{addonBasePath}/audio/{encodedType}/{encodedVideoId}.json{addonBaseQuery}
```

Type ve video ID ayrı path segmentleri olarak encode edilir; addon base path'i ve mevcut query string'i korunur. Repository kontratına selected stream URL, playback header, debrid URL/token, auth header, video hash veya filename verilmez. Addon response'u `audios` listesi içeren bir JSON nesnesidir; aynı raw track ID farklı addon'lardan geldiğinde addon-namespaced effective ID'ler sayesinde ayrı kalır.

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
    externalAudioTracks = listOf(externalTrack)
)
```

Discovery repository'sinin progressive sonuçlarını playback lifecycle'a bağlayan katman listeyi player route'una vermelidir. URL doğrudan progressive ses dosyası olmalıdır (ör. M4A/AAC/MP3 veya vendored extractor'ların desteklediği başka container). External HLS/DASH manifest desteği bu PoC'de yoktur.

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
- Hata fallback'i `currentPosition` ve `playWhenReady` değerlerini yakalayıp yeni source'u aynı konumdan hazırlar.
- Trakt scrobble/progress, resume store ve start-from-beginning kodları değiştirilmemiştir.
- External source video süresinden kısa/uzun olsa bile `clipDurations=false` video timeline'ını kısaltmaz. Server yine de uyumlu dosya sağlamalıdır.

## 10. Doğrulama checklist'i

### Otomatik doğrulama

- PASS — External model JSON round-trip ve bozuk girişte fail-closed davranış.
- PASS — Audio addon response mapping, addon-namespaced stabil ID ve manifest resource karakterizasyonu.
- PASS — Enabled/type/prefix discovery, query-preserving endpoint, concurrent fetch, addon hata izolasyonu ve kurulum-sıralı progressive/final repository sonuçları.
- PASS — Stabil ID, Media3'ün örnek `1:` Format ID rewrite'ından bağımsız kalıyor.
- PASS — Model metadata'sı container içindeki çakışan marker'a üstün geliyor.
- PASS — Video child 0; period offset adjustment ve duration clipping kapalı.
- PASS — External track yokken video source doğrudan korunuyor.
- PASS — Subtitle refresh sonrası external stabil ID restore ve embedded fallback korunuyor.
- PASS — Terminal/duplicate external load error fallback ve stale/release guard.
- PASS — Mevcut `PlayerMediaSourceFactoryTest` regresyon testi.
- PASS — `:app:assembleFullDebug`; repository'nin beklediği signing config için workspace dışındaki throwaway test keystore kullanıldı.
- FAIL — Filtrelenmemiş repository suite'i: 989 testte 13 failure, 1 skipped. Hatalar feature diff'i dışında kalan 10 test sınıfında izole çalıştırmada da aynen tekrarlandı. Bu nedenle repository-wide suite şu an green değildir; external-audio hedefli test sonucu ile karıştırılmamalıdır.

### Cihaz / gerçek medya doğrulaması

- NOT TESTED — Yalnız video playback.
- NOT TESTED — Debrid MKV ve embedded English audio.
- NOT TESTED — Birden fazla external audio'nun menüde görünmesi ve gerçek ses vermesi.
- NOT TESTED — Embedded/external arasında tekrar tekrar geçiş.
- NOT TESTED — Pause/resume, ileri/geri seek ve app exit/resume.
- NOT TESTED — Embedded subtitle, addon subtitle ve local/corrected SRT geçişleri.
- NOT TESTED — External server bağlantısı oynatma sırasında kesildiğinde gerçek cihaz fallback'i.
- NOT TESTED — Duration/seekbar ve Trakt scrobble/progress uçtan uca.
- NOT TESTED — HDR ve Dolby Vision içeriklerinin cihaz üzerindeki video output'u.

Bu maddeler emulator/Android TV cihazı ve uygun fixture medya/server ile release öncesi çalıştırılmalıdır. Otomatik testler mimari kontratları doğrular; gerçek decoder, ağ ve A/V çıktısının yerine geçmez.

## 11. Upstream güncelleme rehberi

Şu an repository'deki `origin`, resmi Nuvio upstream'i gösteriyor ve `dev` branch'i `origin/dev` izliyor. Kişisel fork ile uzun süreli bakım için bir kez:

```bash
git remote rename origin upstream
git remote add origin <YOUR_FORK_GIT_URL>
git push -u origin feature/external-audio-poc
```

Anlamları:

- `upstream`: resmi `NuvioMedia/NuvioTV` repository'si.
- `origin`: sizin yazma yetkiniz olan fork.

Yeni upstream değişikliklerini feature branch'e almak için önerilen yöntem rebase'dir:

```bash
git fetch upstream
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

Başarılı rebase sonrası kişisel fork branch'ini güncelleme:

```bash
git push --force-with-lease origin feature/external-audio-poc
```

`--force-with-lease`, uzaktaki beklenmeyen yeni commit'i ezmemek için düz `--force` yerine kullanılmalıdır.

Temiz bir upstream branch üzerine özelliği yeniden taşımak isterseniz alternatif:

```bash
git fetch upstream
git switch -c feature/external-audio-poc-clean upstream/dev
git cherry-pick 581eab70e^..feature/external-audio-poc
```

Normal bakım için mevcut feature branch'i rebase etmek daha az işlem ve daha kolay test karşılaştırması sağlar. Ayrı `patches/` kopyası tutulmaz; Git commit'leri zaten uygulanabilir ve denetlenebilir patch geçmişidir.

## 12. Conflict risk haritası

HIGH:

- `PlayerMediaSourceFactory.kt`: upstream source/cache/subtitle/audio-delay değişiklikleriyle aynı merkezde.
- `PlayerRuntimeControllerTrackSelection.kt` ve `PlayerRuntimeControllerTracks.kt`: audio/subtitle UI veya track discovery değişirse.
- `Screen.kt`: player route parametreleri değişirse.

MEDIUM:

- `PlayerRuntimeController.kt`, `Initialization.kt`, `Streams.kt`, `Lifecycle.kt`: player yaşam döngüsü veya rebuild akışları değişirse.
- `PlayerNavigationArgs.kt` ve `NuvioNavHost.kt`: navigation yapısı değişirse.
- `PlayerUiState.kt`: track UI modeli değişirse.

LOW:

- Yeni external model/helper/test dosyaları ve bu doküman; upstream ile aynı dosya adına gelmediği sürece.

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

- Logcat'te `External audio load failed; rebuilding without track id=... host=...` mesajını arayın.
- Başarılı fallback'te `External audio fallback active; video and embedded tracks preserved at positionMs=...` görülür.
- Rebuild de başarısızsa `Failed to rebuild main playback after external audio error` görülür.
- Header/token süresi, TLS sertifikası, Android network security ve server range desteğini kontrol edin.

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

Bu küçük ve sıralı commit yapısı upstream rebase, review, cherry-pick ve gerektiğinde kontrollü rollback için korunmalıdır.
