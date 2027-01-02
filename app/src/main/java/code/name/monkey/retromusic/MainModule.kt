package code.name.monkey.retromusic

import androidx.room.Room
import code.name.monkey.retromusic.auto.AutoMusicProvider
import code.name.monkey.retromusic.cast.RetroWebServer
import code.name.monkey.retromusic.db.MIGRATION_23_24
import code.name.monkey.retromusic.db.MIGRATION_24_25
import code.name.monkey.retromusic.db.MIGRATION_25_26
import code.name.monkey.retromusic.db.MIGRATION_26_27
import code.name.monkey.retromusic.db.MIGRATION_27_28
import code.name.monkey.retromusic.db.MIGRATION_28_29
import code.name.monkey.retromusic.db.MIGRATION_29_30
import code.name.monkey.retromusic.db.MIGRATION_30_31
import code.name.monkey.retromusic.db.MIGRATION_31_32
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.IdentifyCacheDao
import code.name.monkey.retromusic.db.DjIntroOutroMarkerDao
import code.name.monkey.retromusic.db.PlayEventDao
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.fragments.stats.StatsViewModel
import code.name.monkey.retromusic.fragments.stats.VaultBackupRepository
import code.name.monkey.retromusic.fragments.stats.VaultRepository
import code.name.monkey.retromusic.db.RetroDatabase
import code.name.monkey.retromusic.service.PlayEventRecorder
import code.name.monkey.retromusic.service.DefaultPlaybackOrigin
import code.name.monkey.retromusic.service.PlaybackOrigin
import code.name.monkey.retromusic.service.VaultPlaybackOrigin
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.albums.AlbumDetailsViewModel
import code.name.monkey.retromusic.fragments.artists.ArtistDetailsViewModel
import code.name.monkey.retromusic.fragments.genres.GenreDetailsViewModel
import code.name.monkey.retromusic.fragments.playlists.PlaylistDetailsViewModel
import code.name.monkey.retromusic.model.Genre
import code.name.monkey.retromusic.network.AcoustidService
import code.name.monkey.retromusic.network.AuddService
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.ElevenLabsService
import code.name.monkey.retromusic.network.LastFmScrobbleService
import code.name.monkey.retromusic.network.ListenBrainzService
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.network.AudioDbService
import code.name.monkey.retromusic.network.FanartTvService
import code.name.monkey.retromusic.network.MusicBrainzSearchService
import code.name.monkey.retromusic.network.MusicBrainzService
import code.name.monkey.retromusic.network.ReleaseRadarService
import code.name.monkey.retromusic.network.provideDefaultCache
import code.name.monkey.retromusic.network.provideLastFmRest
import code.name.monkey.retromusic.network.provideLastFmRetrofit
import code.name.monkey.retromusic.network.provideOkHttp
import code.name.monkey.retromusic.lyrics.provider.LocalLyricsTranslationEngine
import code.name.monkey.retromusic.lyrics.provider.LyricsTranslationStore
import code.name.monkey.retromusic.lyrics.provider.RemoteLyricsTranslationEngine
import code.name.monkey.retromusic.repository.*
import code.name.monkey.retromusic.service.djia.LearnedTasteStore
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.LlmPackManager
import code.name.monkey.retromusic.service.djia.NvidiaAiMetadataAssistant
import code.name.monkey.retromusic.service.djia.AiProviderKeyStore
import code.name.monkey.retromusic.service.djia.AiProviderSettingsStore
import code.name.monkey.retromusic.service.djia.CloudAiMetadataProvider
import code.name.monkey.retromusic.service.djia.DjVoiceElevenLabs
import code.name.monkey.retromusic.service.djia.DjSessionStateStore
import code.name.monkey.retromusic.service.identify.AudioModelDownloader
import code.name.monkey.retromusic.service.identify.FingerprintService
import code.name.monkey.retromusic.service.staging.ImportAssistant
import code.name.monkey.retromusic.service.scene.AmbientSceneController
import code.name.monkey.retromusic.service.vault.VaultLibrarySession
import code.name.monkey.retromusic.service.vault.VaultSessionPreferences
import code.name.monkey.retromusic.service.tasks.DuplicateScanTaskManager
import code.name.monkey.retromusic.service.tasks.LibraryHealthTaskManager
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHistoryManager
import code.name.monkey.retromusic.service.tts.AndroidTtsEngine
import code.name.monkey.retromusic.service.tts.PiperTtsManager
import code.name.monkey.retromusic.service.tts.TtsEngine
import code.name.monkey.retromusic.service.tagflow.TagBackupRepository
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.util.ElevenLabsKeyProvider
import code.name.monkey.retromusic.util.ArtistImageKeyProvider
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module

val networkModule = module {

    factory {
        provideDefaultCache()
    }
    factory {
        provideOkHttp(get(), get())
    }
    single {
        provideLastFmRetrofit(get())
    }
    single {
        provideLastFmRest(get())
    }
    // C1 — identificación por huella (clientes propios: timeouts distintos a Last.fm).
    single { AcoustidService() }
    single { AuddService() }
    single { MusicBrainzService() }
    single { ReleaseRadarService() }
    // A6 — imágenes de artista: Fanart.tv (key del usuario) y TheAudioDB (clave pública "123").
    single { FanartTvService(FanartTvService.createDefaultClient()) }
    single { AudioDbService(AudioDbService.createDefaultClient()) }
    single { ArtistImageKeyProvider(androidContext()) }
    // A4/B3/A5 — metadatos online: clientes propios con timeouts distintos a Last.fm.
    single { LrclibService() }
    // I5 — caché binaria de portadas con TTL, compartida por el cliente de portadas.
    single { CoverDiskCache(androidContext()) }
    single { RulePlaylistStore(androidContext()) }
    single { LyricsTranslationStore(androidContext()) }
    single { RemoteLyricsTranslationEngine(get()) }
    single {
        val djAdapter = get<LlmDjAdapter>()
        LocalLyricsTranslationEngine { prompt, maxTokens, systemPrompt ->
            djAdapter.generateRaw(prompt, maxTokens, systemPrompt)
        }
    }
    single { CoverArtService(get()) }
    single { MusicBrainzSearchService() }
    single { IdentifyKeyProvider(androidContext()) }
    single { NvidiaAiKeyProvider(androidContext()) }
    single { AiProviderSettingsStore(androidContext()) }
    single { AiProviderKeyStore(androidContext()) }
    single { CloudAiMetadataProvider(androidContext(), get(), get()) }
    single { NvidiaAiMetadataAssistant(get(), get(), androidContext()) }

    // C3 — escena de sonido ambiente (opt-in, default OFF).
    single { AmbientSceneController.get(androidContext()) }
    single { TaskCenter.shared() }
    single { TaskHistoryManager(androidContext(), get()) }
    single { DjSessionStateStore(androidContext()) }

    // E2/E3 — scrobbling. Clientes con timeouts propios y SIN logging de body:
    // las requests llevan el token de ListenBrainz y la session key de Last.fm.
    single { ListenBrainzService() }
    single { LastFmScrobbleService() }
    single { ScrobbleKeyProvider(androidContext()) }

    // DJ-V-C — ElevenLabs API (opcional, opt-in del usuario; la clave nunca va en el APK).
    single { ElevenLabsService() }
    single { ElevenLabsKeyProvider(androidContext()) }
    single { DjVoiceElevenLabs(get()) }

    // DJ IA — Plan A: motor LLM local descargable (Pack DJ-LLM). El adaptador es un
    // singleton porque el modelo nativo no debe cargarse dos veces; la carga es lazy.
    single {
        LlmDjAdapter().also { it.init(androidContext()) }
    }
    // Singleton a propósito: el guard anti-descarga-duplicada vive dentro del manager,
    // así que dos instancias permitirían dos descargas concurrentes del mismo pack.
    single {
        LlmPackManager(androidContext())
    }

    // C2 — descarga del modelo YAMNet (~4 MB) para la clasificación de audio con IA.
    single {
        AudioModelDownloader(androidContext())
    }
}

private val roomModule = module {

    single {
        Room.databaseBuilder(androidContext(), RetroDatabase::class.java, "playlist.db")
            .addMigrations(MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32)
            .build()
    }

    factory {
        get<RetroDatabase>().playlistDao()
    }

    factory {
        get<RetroDatabase>().playCountDao()
    }

    factory {
        get<RetroDatabase>().historyDao()
    }

    factory {
        get<RetroDatabase>().playEventDao()
    }

    factory {
        get<RetroDatabase>().vaultItemDao()
    } bind VaultItemDao::class

    factory {
        get<RetroDatabase>().djAudioFeaturesDao()
    } bind DjAudioFeaturesDao::class

    factory {
        get<RetroDatabase>().djIntroOutroMarkerDao()
    } bind DjIntroOutroMarkerDao::class

    factory {
        get<RetroDatabase>().identifyCacheDao()
    } bind IdentifyCacheDao::class

    single {
        IdentifyCacheRepository(get<IdentifyCacheDao>())
    }

    single {
        // El 3er parámetro es el push del scrobbler (E2/E3/E4): al completarse una
        // pista, se encola el envío. Es opcional, así que la estadística nunca depende
        // de que el scrobbler esté configurado.
        PlayEventRecorder(
            get<RetroDatabase>().playEventDao(),
            DefaultPlaybackOrigin,
            get(),
            get<DjAudioFeaturesDao>(),
            LearnedTasteStore(androidContext())
        )
    } bind PlayEventRecorder::class

    single {
        DefaultPlaybackOrigin
    } bind PlaybackOrigin::class

    factory {
        VaultPlaybackOrigin()
    } bind VaultPlaybackOrigin::class

    single {
        RealRoomRepository(get(), get(), get(), get<DjAudioFeaturesDao>(), androidContext())
    } bind RoomRepository::class
}
private val autoModule = module {
    single {
        AutoMusicProvider(
            androidContext(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get()
        )
    }
}
private val mainModule = module {
    single {
        androidContext().contentResolver
    }
    single {
        RetroWebServer(get())
    }
}
private val dataModule = module {
    single { AppActivityRepository(androidContext()) }

    single { PendingTagQueueRepository(androidContext()) }
    single { TagSnapshotStore(androidContext()) }
    single { TagBackupRepository(androidContext(), get()) }

    single {
        RealRepository(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    } bind Repository::class

    single {
        MetadataRepository(get(), get(), get(), get(), androidContext())
    }

    single {
        ReleaseRadarRepository(androidContext(), get(), get(), { PreferenceUtil.releaseRadarEnabled })
    }

    single {
        AudioOutputRepository(androidContext())
    }

    single {
        RealSongRepository(get())
    } bind SongRepository::class

    single {
        RealGenreRepository(get(), get())
    } bind GenreRepository::class

    single {
        RealAlbumRepository(get())
    } bind AlbumRepository::class

    single {
        RealArtistRepository(get(), get())
    } bind ArtistRepository::class

    single {
        RealPlaylistRepository(get())
    } bind PlaylistRepository::class

    single {
        RealTopPlayedRepository(get(), get(), get(), get())
    } bind TopPlayedRepository::class

    single {
        RealLastAddedRepository(
            get(),
            get(),
            get()
        )
    } bind LastAddedRepository::class

    single {
        RealSearchRepository(
            get(),
            get(),
            get(),
            get(),
            get()
        )
    }
    single {
        RealLocalDataRepository(get())
    } bind LocalDataRepository::class

    single {
        StatsRepository(get<PlayEventDao>())
    }

    // D6 — repositorio de stats remotas de ListenBrainz (historial + agregados).
    // MainModule: binding libre para este repositorio.
    single {
        RemoteStatsRepository(androidContext(), get(), get())
    } bind RemoteStatsRepository::class

    single {
        IdentifyRepository(
            get(), get(), get(), get(),
            context = androidContext(),
            persistentCache = get()
        )
    }

    // A2 — revisión en lote de discrepancias de artista con el proveedor configurado.
    single {
        ArtistMismatchScanRepository(
            androidContext(),
            get<IdentifyRepository>()
        )
    }

    // C4 — deduplicación por huella acústica (Hamming).
    single {
        DuplicateScanRepository(
            androidContext(),
            get<SongRepository>(),
            FingerprintService
        )
    }
    single {
        DuplicateScanTaskManager(androidContext(), get(), get())
    }
    single {
        LibraryHealthTaskManager(androidContext(), get(), get())
    }

    // H3 — renombrado de archivos por patrón.
    single {
        RealRenameService(androidContext())
    } bind RenameService::class

    // E2/E3/E4 — scrobbling: filtro de eventos, cola offline persistente y orquestador.
    // La cola vive en un JSON de filesDir (no en Room) a propósito: es chica y efímera,
    // así no se toca el esquema de la DB.
    single {
        ScrobbleRepository()
    }

    single {
        ScrobbleQueueRepository(androidContext())
    }

    single {
        // Orden del constructor: (queue, scrobbleRepository, keys, listenBrainz, lastFm,
        // playEventDao). Koin resuelve cada get() por tipo, no por posición.
        ScrobbleDispatcher(get(), get(), get(), get(), get(), get<PlayEventDao>(), get())
    }
}

private val viewModules = module {

    single { VaultLibrarySession() }
    single { VaultSessionPreferences(androidContext()) }

    viewModel {
        LibraryViewModel(get(), get(), get(), get())
    }

    viewModel {
        StatsViewModel(get()) { get<AlbumRepository>().albums().associate { album ->
            code.name.monkey.retromusic.fragments.stats.WrappedMetricsCalculator.albumKey(
                album.artistName, album.title
            ) to album.songCount
        } }
    }

    single {
        VaultRepository(get(), get<VaultItemDao>())
    }

    single {
        LibraryImportRepository(get())
    }

    single {
        ImportAssistant(get(), get<VaultItemDao>())
    }

    single {
        VaultBackupRepository(get(), get<VaultItemDao>())
    }

    viewModel { (albumId: Long) ->
        AlbumDetailsViewModel(
            get(),
            albumId
        )
    }

    viewModel { (artistId: Long?, artistName: String?, albumArtist: Boolean) ->
        ArtistDetailsViewModel(
            get(),
            artistId,
            artistName,
            albumArtist
        )
    }

    viewModel { (playlistId: Long) ->
        PlaylistDetailsViewModel(
            get(),
            playlistId
        )
    }

    viewModel { (genre: Genre) ->
        GenreDetailsViewModel(
            get(),
            genre
        )
    }
}

private val ttsModule = module {
    single { AndroidTtsEngine(androidContext()) }
    single<TtsEngine> { PiperTtsManager(androidContext(), get<AndroidTtsEngine>()) }
}

val appModules = listOf(mainModule, dataModule, autoModule, viewModules, networkModule, roomModule, ttsModule)