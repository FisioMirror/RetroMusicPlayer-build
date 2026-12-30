package code.name.monkey.retromusic.service.djia

enum class DjSurface {
    HOME,
    PLAYER,
    TAG_EDITOR,
    IDENTIFY,
    VAULT,
    STATS,
    DJ_SESSION
}

data class DjTrackContext(
    val id: Long,
    val title: String,
    val artist: String,
    val isVault: Boolean
)

data class DjAssistantContext(
    val surface: DjSurface = DjSurface.HOME,
    val currentTrack: DjTrackContext? = null,
    val vaultUnlocked: Boolean = false,
    val pendingTags: Int = 0,
    val mood: String? = null,
    val audioUploadAuthorized: Boolean = false,
    val networkMetadataAuthorized: Boolean = true,
    val status: String? = null,
    val activity: String? = null
)

object DjAssistantContextStore {
    private var state = DjAssistantContext()

    @Synchronized
    fun snapshot(): DjAssistantContext = state

    @Synchronized
    fun update(transform: (DjAssistantContext) -> DjAssistantContext): DjAssistantContext {
        state = transform(state)
        return state
    }

    @Synchronized
    fun reset() {
        state = DjAssistantContext()
    }
}

enum class DjAction {
    PLAYBACK,
    NAVIGATION,
    NOW_PLAYING,
    OPEN_VAULT,
    PLAY_QUERY,
    TAG_EDITOR,
    IDENTIFY_AUDIO,
    NETWORK_METADATA,
    WRITE_TAGS
}

data class DjActionRequest(
    val action: DjAction,
    val track: DjTrackContext? = null,
    val query: String? = null
)

enum class DjAuthorization {
    ALLOWED,
    CONFIRMATION_REQUIRED,
    DENIED
}

object DjAssistantPolicy {
    fun authorize(request: DjActionRequest, context: DjAssistantContext): DjAuthorization {
        val track = request.track ?: context.currentTrack
        val isVault = track?.isVault == true
        if (isVault) {
            return when (request.action) {
                DjAction.OPEN_VAULT -> if (context.vaultUnlocked) {
                    DjAuthorization.ALLOWED
                } else {
                    DjAuthorization.CONFIRMATION_REQUIRED
                }
                DjAction.PLAYBACK,
                DjAction.PLAY_QUERY,
                DjAction.TAG_EDITOR -> if (context.vaultUnlocked) {
                    DjAuthorization.ALLOWED
                } else {
                    DjAuthorization.DENIED
                }
                DjAction.NOW_PLAYING,
                DjAction.IDENTIFY_AUDIO,
                DjAction.NETWORK_METADATA,
                DjAction.WRITE_TAGS -> DjAuthorization.DENIED
                else -> DjAuthorization.ALLOWED
            }
        }
        return when (request.action) {
            DjAction.OPEN_VAULT -> if (context.vaultUnlocked) {
                DjAuthorization.ALLOWED
            } else {
                DjAuthorization.CONFIRMATION_REQUIRED
            }
            DjAction.IDENTIFY_AUDIO -> if (context.audioUploadAuthorized) {
                DjAuthorization.ALLOWED
            } else {
                DjAuthorization.DENIED
            }
            DjAction.NETWORK_METADATA -> if (context.networkMetadataAuthorized) {
                DjAuthorization.ALLOWED
            } else {
                DjAuthorization.DENIED
            }
            DjAction.WRITE_TAGS -> DjAuthorization.CONFIRMATION_REQUIRED
            else -> DjAuthorization.ALLOWED
        }
    }
}
