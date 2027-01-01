package code.name.monkey.retromusic.activities.djia

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.extensions.djLinkToScroll
import code.name.monkey.retromusic.extensions.djScreenEnter
import code.name.monkey.retromusic.extensions.djScreenExit
import code.name.monkey.retromusic.extensions.djSpringIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.InternalAudioEffectsActivity
import code.name.monkey.retromusic.activities.MainActivity
import code.name.monkey.retromusic.activities.MusicToolsLauncher
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.databinding.ActivityDjAssistantBinding
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.applyDjHeroSurface
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.djBreathe
import code.name.monkey.retromusic.extensions.djStopBreathe
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.SongEntity
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.RenameService
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.RenameStatus
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.repository.TopGenreRow
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.djia.DjAssistantCommand
import code.name.monkey.retromusic.service.djia.DjContextualCommand
import code.name.monkey.retromusic.service.djia.DjContextualLibraryPlanner
import code.name.monkey.retromusic.service.djia.DjAssistantCommandParser
import code.name.monkey.retromusic.service.djia.DjRepeatMode
import code.name.monkey.retromusic.service.djia.DjStatsPeriod
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjAssistantMessage
import code.name.monkey.retromusic.service.djia.DjAssistantMessageKind
import code.name.monkey.retromusic.service.djia.DjAssistantMetadataField
import code.name.monkey.retromusic.service.djia.DjAssistantSessionField
import code.name.monkey.retromusic.service.djia.DjUnifiedTool
import code.name.monkey.retromusic.service.djia.DjConversationStore
import code.name.monkey.retromusic.service.djia.DjSessionStateStore
import code.name.monkey.retromusic.service.djia.DjFreeTextParser
import code.name.monkey.retromusic.service.djia.DjIaEngine
import code.name.monkey.retromusic.service.djia.DjIntentProtocol
import code.name.monkey.retromusic.service.djia.DjVoiceCommands
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.SmartMixPlaylistBuilder
import code.name.monkey.retromusic.service.djia.updateSong
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHandle
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.service.tasks.TaskNotificationManager
import code.name.monkey.retromusic.service.tasks.TaskResultRecorder
import code.name.monkey.retromusic.service.tasks.TaskCancelledException
import code.name.monkey.retromusic.service.tts.TtsEngine
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.MusicUtil
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey
import org.koin.android.ext.android.inject
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class DjAssistantActivity : AbsThemeActivity() {
    companion object {
        const val EXTRA_INITIAL_COMMAND = "dj_initial_command"
    }

    private lateinit var binding: ActivityDjAssistantBinding
    private val songRepository by inject<SongRepository>()
    private val statsRepository by inject<StatsRepository>()
    private val renameService by inject<RenameService>()
    private val audioFeaturesDao by inject<DjAudioFeaturesDao>()
    private val repository by inject<Repository>()
    private val llmAdapter by inject<LlmDjAdapter>()
    private val taskCenter by inject<TaskCenter>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val conversationStore by lazy { DjConversationStore(this) }
    private val sessionStateStore by inject<DjSessionStateStore>()
    private val ttsEngine by inject<TtsEngine>()
    private val taskNotifications by lazy { TaskNotificationManager(this) }
    private val taskResultRecorder by lazy { TaskResultRecorder(appActivityRepository) }
    private val messageAdapter = DjAssistantMessageAdapter(
        onDelete = ::deleteMessage,
        onTrackClick = ::playMessageTrack,
        onLongPress = ::showMessageMenu
    )
    private var messages = listOf<DjAssistantMessage>()
    private var currentRules = DjIaEngine.MixRules()
    private var activePlaylistHandle: TaskHandle? = null
    private var voiceResponsesEnabled = false

    private val voiceInput = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val phrase = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.trim().orEmpty()
        if (phrase.isNotBlank()) {
            binding.etCommand.setText(phrase)
            submitCommand(phrase)
        }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchVoiceInput() else Toast.makeText(this, R.string.dj_session_voice_permission_denied, Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        djScreenEnter()
        binding = ActivityDjAssistantBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        voiceResponsesEnabled = PreferenceUtil.djVoiceEnabled
        updateSpeakButton()
        binding.btnSpeak.setOnClickListener {
            voiceResponsesEnabled = !voiceResponsesEnabled
            PreferenceUtil.djVoiceEnabled = voiceResponsesEnabled
            if (!voiceResponsesEnabled) ttsEngine.stop()
            updateSpeakButton()
        }
        binding.btnPiper.setOnClickListener {
            PreferenceUtil.djVoicePiperEnabled = !PreferenceUtil.djVoicePiperEnabled
            ttsEngine.stop()
            updateSpeakButton()
            Toast.makeText(
                this,
                if (PreferenceUtil.djVoicePiperEnabled) R.string.dj_voice_piper_selected
                else R.string.dj_voice_piper_off,
                Toast.LENGTH_SHORT
            ).show()
        }
        binding.messages.adapter = messageAdapter
        binding.btnSend.setOnClickListener { submitCommand(binding.etCommand.text?.toString().orEmpty()) }
        binding.etCommand.setOnEditorActionListener { _, _, _ ->
            submitCommand(binding.etCommand.text?.toString().orEmpty())
            true
        }
        binding.btnMic.setOnClickListener { requestVoiceInput() }
        binding.btnStats.setOnClickListener { showStats() }
        binding.btnComment.setOnClickListener {
            binding.etCommand.setText(getString(R.string.dj_assistant_comment_prefix))
            binding.etCommand.requestFocus()
        }
        binding.btnPlaylist.setOnClickListener { showPlaylistPrompt() }
        binding.btnAudioEffects.setOnClickListener {
            startActivity(Intent(this, InternalAudioEffectsActivity::class.java))
        }
        binding.btnTagTools.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.TAG_TOOLS)
        }
        binding.btnIdentify.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.IDENTIFY)
        }
        binding.btnDuplicates.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.DUPLICATES)
        }
        binding.btnSearch.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.SEARCH)
        }
        binding.btnPlaylists.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.PLAYLISTS)
        }
        binding.btnRecommendations.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.RECOMMENDATIONS)
        }
        binding.btnDriveCloud.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.DRIVE_CLOUD)
        }
        binding.btnJam.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.JAM)
        }
        binding.btnVault.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.VAULT)
        }
        binding.btnDjSession.setOnClickListener {
            MusicToolsLauncher.launch(this, DjUnifiedTool.DJ_SESSIONS)
        }
        binding.btnClearHistory.setOnClickListener { confirmClearHistory() }
        binding.btnCancelTask.setOnClickListener { activePlaylistHandle?.cancel() }
        setupUiPolish()
        setupSuggestionChips()
        loadHistory()
        val initialCommand = intent.getStringExtra(EXTRA_INITIAL_COMMAND)
        if (!initialCommand.isNullOrBlank()) {
            intent.removeExtra(EXTRA_INITIAL_COMMAND)
            submitCommand(initialCommand)
        }
    }

    /**
     * Lovable-UI-DJ: asistente como conversación. Hero sólido teñido con el acento, avatar
     * circular con ecualizador que sólo se mueve mientras el DJ trabaja, atajos en pastillas,
     * enviar habilitado sólo con texto y botón cancelar visible durante tareas largas.
     */
    private fun setupUiPolish() {
        val accent = DjPalette.accent(this)
        binding.assistantHero.applyDjHeroSurface(0.12f)
        binding.assistantOverline.setTextColor(accent)
        binding.assistantAvatar.background = roundedBg(
            DjPalette.tint(this, 0.24f),
            dpToPx(24).toFloat()
        )
        binding.emptyBadge.background = roundedBg(
            DjPalette.tint(this, 0.14f),
            dpToPx(36).toFloat()
        )
        binding.emptyIcon.setColorFilter(accent)
        listOf(
            binding.btnStats,
            binding.btnPlaylist,
            binding.btnAudioEffects,
            binding.btnTagTools,
            binding.btnIdentify,
            binding.btnDuplicates,
            binding.btnSearch,
            binding.btnPlaylists,
            binding.btnRecommendations,
            binding.btnDriveCloud,
            binding.btnJam,
            binding.btnVault,
            binding.btnDjSession,
            binding.btnComment,
            binding.btnSpeak,
            binding.btnPiper,
            binding.btnClearHistory
        ).forEach { it.applyDjTonal(0.08f) }
        binding.btnClearHistory.iconTint =
            android.content.res.ColorStateList.valueOf(DjPalette.onSurfaceVariant(this))
        binding.btnCancelTask.applyDjOutlined()

        binding.assistantBars.setActive(false)
        binding.assistantBars.popIn(70L)
        binding.empty.fadeSlideIn(120L, 10f, 320L)
        binding.tvAssistantStatus.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                setWorkingUi(s?.toString() == getString(R.string.dj_assistant_thinking))
            }
        })

        updateSendEnabled()
        binding.etCommand.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = updateSendEnabled()
        })

        listOf(
            binding.btnStats,
            binding.btnPlaylist,
            binding.btnAudioEffects,
            binding.btnTagTools,
            binding.btnIdentify,
            binding.btnDuplicates,
            binding.btnSearch,
            binding.btnPlaylists,
            binding.btnRecommendations,
            binding.btnDriveCloud,
            binding.btnJam,
            binding.btnVault,
            binding.btnDjSession,
            binding.btnComment,
            binding.btnClearHistory,
            binding.btnSpeak,
            binding.btnPiper,
            binding.btnMic,
            binding.btnSend,
            binding.btnCancelTask
        ).forEach { it.installPressSpring() }
        listOf(
            binding.btnStats,
            binding.btnPlaylist,
            binding.btnAudioEffects,
            binding.btnTagTools,
            binding.btnIdentify,
            binding.btnDuplicates,
            binding.btnSearch,
            binding.btnPlaylists,
            binding.btnRecommendations,
            binding.btnDriveCloud,
            binding.btnJam,
            binding.btnVault,
            binding.btnDjSession,
            binding.btnComment,
            binding.btnSpeak,
            binding.btnPiper,
            binding.btnClearHistory
        ).forEachIndexed { index, view -> view.fadeSlideIn(160L + index * 40L, 10f, 280L) }
        binding.suggestionChips.fadeSlideIn(120L, 8f, 300L)

        // Pase 2: burbuja "escribiendo" y toolbar que se asienta al desplazar el chat.
        binding.assistantTyping.background = roundedBg(
            DjPalette.tint(this, 0.12f),
            dpToPx(18).toFloat()
        )
        binding.toolbar.djLinkToScroll(binding.messages, binding.toolbar.title ?: "")
        setupQuickActionsOverflow()
    }

    private var quickActionsExpanded = false
    private var moreActionsButton: com.google.android.material.button.MaterialButton? = null

    /**
     * Pase 2: 17 acciones en fila eran ruido. Se dejan a la vista las que más se usan y el
     * resto se despliega con "Más" (escalonado, spring M3), al estilo de las acciones de
     * YouTube Music / Spotify. Los IDs y listeners de cada botón no cambian.
     */
    private fun setupQuickActionsOverflow() {
        val row = binding.btnStats.parent as? LinearLayout ?: return
        val priority = listOf(
            binding.btnDjSession,
            binding.btnRecommendations,
            binding.btnPlaylist,
            binding.btnSearch,
            binding.btnStats,
            binding.btnSpeak
        )
        val rest = (0 until row.childCount).map { row.getChildAt(it) }.filter { it !in priority }
        row.removeAllViews()
        priority.forEach { row.addView(it) }
        val more = com.google.android.material.button.MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dpToPx(8) }
            isAllCaps = false
            insetTop = 0
            insetBottom = 0
            minHeight = dpToPx(40)
            cornerRadius = dpToPx(20)
            iconPadding = dpToPx(4)
            setIconResource(R.drawable.dj_ic_chevron_right)
            iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_END
            applyDjOutlined()
            installPressSpring()
            setOnClickListener { setQuickActionsExpanded(!quickActionsExpanded, rest) }
        }
        moreActionsButton = more
        row.addView(more)
        rest.forEach { row.addView(it) }
        setQuickActionsExpanded(false, rest, animate = false)
    }

    private fun setQuickActionsExpanded(expanded: Boolean, rest: List<View>, animate: Boolean = true) {
        quickActionsExpanded = expanded
        moreActionsButton?.apply {
            setText(if (expanded) R.string.dj_ui_less_actions else R.string.dj_ui_more_actions)
            contentDescription = getString(
                if (expanded) R.string.dj_ui_less_actions_description
                else R.string.dj_ui_more_actions_description
            )
        }
        rest.forEachIndexed { index, view ->
            if (expanded) {
                view.visibility = View.VISIBLE
                if (animate) view.djSpringIn(index * 30L, 0f, 0.86f)
            } else {
                view.animate().cancel()
                view.visibility = View.GONE
            }
        }
        if (animate) binding.root.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Chips de sugerencias de comandos bajo el input; al tocar completan el texto. */
    private fun setupSuggestionChips() {
        // Pase 3: la primera sugerencia cambia según el momento del día (como los "mixes"
        // de mañana/noche de Spotify y YouTube Music).
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val dayPart = when (hour) {
            in 5..11 -> R.string.dj_ui_suggest_morning to "quiero música con energía para arrancar el día"
            in 12..17 -> R.string.dj_ui_suggest_afternoon to "quiero música para concentrarme"
            in 18..22 -> R.string.dj_ui_suggest_evening to "quiero música relajada para la noche"
            else -> R.string.dj_ui_suggest_late to "quiero música tranquila para dormir"
        }
        val suggestions = listOf(dayPart) + listOf(
            R.string.dj_suggest_rock_study to "quiero escuchar rock para estudiar",
            R.string.dj_suggest_artist to "dame canciones de ",
            R.string.dj_suggest_playlists to "mis playlists",
            R.string.dj_suggest_nowplaying to "¿qué está sonando?",
            R.string.dj_suggest_topartist to "mi artista favorito",
            R.string.dj_suggest_shuffle to "activá el aleatorio",
            R.string.dj_suggest_help to "ayuda"
        )
        val gap = dpToPx(8)
        suggestions.forEach { (labelRes, commandText) ->
            val chip = com.google.android.material.button.MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = gap }
                text = getString(labelRes)
                textSize = 12f
                isAllCaps = false
                cornerRadius = dpToPx(18)
                insetTop = 0
                insetBottom = 0
                minHeight = dpToPx(36)
                applyDjTonal(0.10f)
                installPressSpring()
                setOnClickListener {
                    binding.etCommand.setText(commandText)
                    binding.etCommand.requestFocus()
                    if (!commandText.endsWith(" ")) submitCommand(commandText)
                }
            }
            binding.suggestionChips.addView(chip)
        }
    }

    /** Estado "trabajando": barras vivas, avatar que respira y cancelar a la vista. */
    private fun setWorkingUi(working: Boolean) {
        binding.assistantBars.setActive(working)
        if (working && binding.assistantTyping.visibility != View.VISIBLE) {
            binding.assistantTyping.visibility = View.VISIBLE
            binding.assistantTyping.djSpringIn(0L, 10f, 0.8f)
        } else if (!working && binding.assistantTyping.visibility == View.VISIBLE) {
            if (motionEnabled()) {
                binding.assistantTyping.animate().cancel()
                binding.assistantTyping.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f)
                    .setDuration(code.name.monkey.retromusic.extensions.DjMotionTokens.EXIT_MS)
                    .setInterpolator(code.name.monkey.retromusic.extensions.DjMotionTokens.exit)
                    .withEndAction {
                        binding.assistantTyping.visibility = View.GONE
                        binding.assistantTyping.alpha = 1f
                        binding.assistantTyping.scaleX = 1f
                        binding.assistantTyping.scaleY = 1f
                    }.start()
            } else {
                binding.assistantTyping.visibility = View.GONE
            }
        }
        if (working) {
            binding.assistantAvatar.djBreathe(1.06f, 1600L)
            if (binding.btnCancelTask.visibility == View.VISIBLE) {
                binding.btnCancelTask.fadeSlideIn(0L, 8f, 220L)
            }
        } else {
            binding.assistantAvatar.djStopBreathe()
        }
    }

    private fun updateSendEnabled() {
        val hasText = !binding.etCommand.text.isNullOrBlank()
        binding.btnSend.isEnabled = hasText
        val targetAlpha = if (hasText) 1f else 0.45f
        if (!motionEnabled()) {
            binding.btnSend.animate().cancel()
            binding.btnSend.alpha = targetAlpha
        } else {
            binding.btnSend.animate().alpha(targetAlpha).setDuration(160L).start()
        }
    }

    private fun updateSpeakButton() {
        val label = getString(
            if (voiceResponsesEnabled) R.string.dj_assistant_speak_on else R.string.dj_assistant_speak_off
        )
        binding.btnSpeak.text = label
        binding.btnSpeak.contentDescription = label
        // Lovable-UI-DJ: la voz activa se marca con el acento (estado visible, no sólo texto).
        val accent = DjPalette.accent(this)
        binding.btnSpeak.backgroundTintList = android.content.res.ColorStateList.valueOf(
            DjPalette.tint(this, if (voiceResponsesEnabled) 0.30f else 0.08f)
        )
        binding.btnSpeak.iconTint = android.content.res.ColorStateList.valueOf(
            if (voiceResponsesEnabled) accent else DjPalette.onSurfaceVariant(this)
        )
        binding.btnPiper.setText(
            if (PreferenceUtil.djVoicePiperEnabled) R.string.dj_voice_piper_on
            else R.string.dj_voice_piper_off
        )
        binding.btnPiper.contentDescription = getString(
            if (PreferenceUtil.djVoicePiperEnabled) R.string.dj_voice_piper_on
            else R.string.dj_voice_piper_off
        )
    }

    private fun loadHistory() {
        lifecycleScope.launch {
            try {
                val history = withContext(Dispatchers.IO) { conversationStore.history() }
                withContext(Dispatchers.Main) {
                    messages = history
                    messageAdapter.submit(messages)
                    binding.empty.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    binding.empty.visibility = View.VISIBLE
                    Toast.makeText(this@DjAssistantActivity, R.string.dj_assistant_history_error, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun submitCommand(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        binding.etCommand.setText("")
        appendMessage(DjAssistantMessageKind.USER, text)
        executeCommand(DjAssistantCommandParser.parse(text), text)
    }

    /** Ejecuta un comando tipificado; reutilizado por el parser determinístico y por el puente LLM. */
    private fun executeCommand(command: DjAssistantCommand, raw: String) {
        when (command) {
            is DjAssistantCommand.Comment -> saveComment(command.text)
            is DjAssistantCommand.Playlist -> startPlaylist(command.prompt)
            is DjAssistantCommand.Contextual -> executeContextualCommand(command.command)
            is DjAssistantCommand.Tool -> launchTool(command.tool)
            DjAssistantCommand.Stats -> showStats()
            is DjAssistantCommand.MetadataChange -> confirmMetadataChange(command.field, command.value)
            is DjAssistantCommand.SessionState -> updateSessionState(command.field, command.value)
            is DjAssistantCommand.Rules -> applyRules(command.result)
            is DjAssistantCommand.Voice -> executeVoice(command.command, raw)
            is DjAssistantCommand.Search -> searchAndPlay(command.query)
            is DjAssistantCommand.PlayArtist -> playArtistCommand(command.artist, command.limit)
            DjAssistantCommand.ListPlaylists -> listUserPlaylists()
            is DjAssistantCommand.OpenPlaylist -> openPlaylistByName(command.name)
            is DjAssistantCommand.DeletePlaylist -> confirmDeletePlaylist(command.name)
            is DjAssistantCommand.RenamePlaylist -> renamePlaylist(command.oldName, command.newName)
            DjAssistantCommand.FavoriteToggle -> toggleCurrentFavorite()
            DjAssistantCommand.QueueList -> showQueue()
            DjAssistantCommand.QueueClear -> confirmClearQueue()
            is DjAssistantCommand.StatsPeriod -> showStatsPeriod(command.period)
            DjAssistantCommand.TopArtists -> showTopArtists()
            DjAssistantCommand.TopSongs -> showTopSongs()
            DjAssistantCommand.TopGenres -> showTopGenres()
            DjAssistantCommand.Help -> showHelp()
            is DjAssistantCommand.ShuffleMode -> setShuffle(command.enabled)
            is DjAssistantCommand.RepeatMode -> setRepeat(command.mode)
            is DjAssistantCommand.RenameCurrent -> confirmRenameCurrent(command.newName)
            is DjAssistantCommand.Text -> interpretWithLocalLlm(command.raw)
            DjAssistantCommand.Unknown -> appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_session_voice_unknown))
        }
    }

    /**
     * Puente LLM → acción: cuando el mensaje es chat libre y no matchea los parsers
     * determinísticos, se le pide al modelo local que clasifique la intención entre
     * las acciones ejecutables ([DjIntentProtocol]). Si devuelve una acción válida se
     * ejecuta; si no, se muestra la respuesta del modelo como chat o se hace fallback
     * al chat local tradicional. Si el modelo no está disponible, fallback directo.
     */
    private fun interpretWithLocalLlm(raw: String) {
        lifecycleScope.launch {
            val contextText = currentAssistantContextText()
            val response = withContext(Dispatchers.IO) {
                llmAdapter.generateRaw(
                    prompt = DjIntentProtocol.buildPrompt(raw, contextText),
                    maxTokens = 150,
                    systemPrompt = "Sos un asistente DJ local de un reproductor musical. " +
                        "Clasificá la intención del usuario en una acción de la app o chat libre. " +
                        "Respondé ONLY en el formato ACTION/ARG pedido, en español."
                )
            }
            val intent = DjIntentProtocol.parseIntent(response)
            if (intent != null) {
                executeCommand(intent, raw)
                return@launch
            }
            val chatText = response
                ?.lines()
                ?.filterNot {
                    val t = it.trim()
                    t.startsWith("ACTION:") || t.startsWith("ARG:") || t.equals("none", ignoreCase = true)
                }
                ?.joinToString("\n")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            if (chatText != null) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, chatText.take(2_000))
            } else {
                chatLocally(raw)
            }
        }
    }

    private fun currentAssistantContextText(): String {
        val current = currentSong()?.takeIf { !it.isVaultContent(this) }
        val context = DjAssistantContextStore.snapshot()
        return buildString {
            current?.let { append("Canción actual: ${it.title} — ${it.artistName}\n") }
            context.mood?.let { append("Estado de sesión: $it\n") }
            context.status?.let { append("Estado: $it\n") }
            context.activity?.let { append("Actividad: $it\n") }
        }
    }

    private fun launchTool(tool: DjUnifiedTool) {
        MusicToolsLauncher.launch(this, tool)
    }

    private fun appendMessage(
        kind: DjAssistantMessageKind,
        text: String,
        track: Song? = null,
        comment: Boolean = false
    ) {
        if (text.isBlank()) return
        val song = track?.takeIf { !it.isVaultContent(this) }
        val message = DjAssistantMessage(
            id = UUID.randomUUID().toString(),
            kind = if (comment) DjAssistantMessageKind.COMMENT else kind,
            text = text.take(2_000),
            createdAt = System.currentTimeMillis(),
            trackId = song?.id,
            trackTitle = song?.title,
            trackArtist = song?.artistName
        )
        if (voiceResponsesEnabled && kind == DjAssistantMessageKind.ASSISTANT) {
            ttsEngine.speak(text)
        }
        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { conversationStore.add(message) }
                withContext(Dispatchers.Main) {
                    messages = (listOf(saved) + messages).take(200)
                    messageAdapter.submit(messages)
                    binding.empty.visibility = View.GONE
                    binding.messages.scrollToPosition(0)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DjAssistantActivity, R.string.dj_assistant_history_error, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Pase 3: reproduce la canción a la que hace referencia una burbuja. */
    private fun playMessageTrack(message: DjAssistantMessage) {
        val id = message.trackId ?: return
        lifecycleScope.launch {
            val song = withContext(Dispatchers.IO) { runCatching { songRepository.song(id) }.getOrNull() }
            if (isDestroyed) return@launch
            if (song == null || song.id <= 0L || song.isVaultContent(this@DjAssistantActivity)) {
                Toast.makeText(this@DjAssistantActivity, R.string.dj_ui_assistant_track_missing, Toast.LENGTH_SHORT).show()
                return@launch
            }
            MusicPlayerRemote.openQueue(listOf(song), 0, true)
        }
    }

    /** Pase 3: copiar, volver a escuchar (TTS) o eliminar una burbuja. */
    private fun showMessageMenu(anchor: View, message: DjAssistantMessage) {
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        android.widget.PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.dj_ui_assistant_copy)
            if (message.kind != DjAssistantMessageKind.USER) {
                menu.add(0, 2, 1, R.string.dj_ui_assistant_speak_again)
            } else {
                menu.add(0, 4, 1, R.string.dj_ui_assistant_send_again)
            }
            menu.add(0, 3, 2, R.string.dj_ui_assistant_delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> {
                        val cm = getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("DJ", message.text))
                        // Android 13+ ya muestra su propio aviso al copiar.
                        if (android.os.Build.VERSION.SDK_INT < 33) {
                            Toast.makeText(this@DjAssistantActivity, R.string.dj_ui_assistant_copied, Toast.LENGTH_SHORT).show()
                        }
                    }
                    2 -> ttsEngine.speak(message.text)
                    3 -> deleteMessage(message)
                    4 -> submitCommand(message.text)
                }
                true
            }
        }.show()
    }

    private fun deleteMessage(message: DjAssistantMessage) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { conversationStore.delete(message.id) }
            withContext(Dispatchers.Main) {
                messages = messages.filterNot { it.id == message.id }
                messageAdapter.submit(messages)
                binding.empty.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun confirmClearHistory() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_assistant_clear_history)
            .setMessage(R.string.dj_assistant_clear_confirm)
            .setPositiveButton(R.string.dj_assistant_clear_history) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { conversationStore.clear() }
                    withContext(Dispatchers.Main) {
                        messages = emptyList()
                        messageAdapter.submit(messages)
                        binding.empty.visibility = View.VISIBLE
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun currentSong(): Song? {
        val song = runCatching { MusicPlayerRemote.currentSong }.getOrNull() ?: return null
        return song.takeIf { it.id > 0L && it != Song.emptySong }
    }

    private fun saveComment(text: String) {
        if (text.isBlank()) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_comment_empty))
            return
        }
        val song = currentSong()
        if (song == null) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_no_current_song))
            return
        }
        if (song.isVaultContent(this)) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_vault_blocked))
            return
        }
        appendMessage(DjAssistantMessageKind.COMMENT, text, song, comment = true)
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_comment_saved))
    }

    private fun showStats() {
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                val from = now - 30L * 24 * 60 * 60 * 1000
                val result = withContext(Dispatchers.IO) {
                    val count = statsRepository.countEvents(from, now, includeVault = false)
                    val minutes = statsRepository.totalMinutes(from, now, includeVault = false)
                    val songs = statsRepository.distinctSongs(from, now, includeVault = false)
                    val artists = statsRepository.distinctArtists(from, now, includeVault = false)
                    val genres = statsRepository.topGenres(from, now, 3, includeVault = false)
                    StatsSnapshot(count, minutes, songs, artists, genres)
                }
                val top = result.genres.joinToString(", ") { "${it.genre} (${it.plays})" }
                val suffix = if (top.isBlank()) "" else getString(R.string.dj_assistant_stats_top, top)
                val text = getString(
                    R.string.dj_assistant_stats_result,
                    result.count,
                    result.minutes,
                    result.songs,
                    result.artists,
                    suffix
                )
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    if (result.count == 0L) getString(R.string.dj_assistant_stats_empty) else text
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_chat_error))
            }
        }
    }

    private fun applyRules(result: DjFreeTextParser.Result) {
        currentRules = result.rules
        DjAssistantContextStore.update { it.copy(mood = result.summary) }
        sessionStateStore.write(DjAssistantContextStore.snapshot())
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_rules_applied, result.summary))
    }

    private fun updateSessionState(field: DjAssistantSessionField, value: String) {
        if (value.isBlank()) return
        DjAssistantContextStore.update { context ->
            when (field) {
                DjAssistantSessionField.STATUS -> context.copy(status = value, mood = value)
                DjAssistantSessionField.ACTIVITY -> context.copy(activity = value)
            }
        }
        sessionStateStore.write(DjAssistantContextStore.snapshot())
        appendMessage(
            DjAssistantMessageKind.ASSISTANT,
            getString(
                if (field == DjAssistantSessionField.STATUS) R.string.dj_assistant_session_updated else R.string.dj_assistant_activity_updated,
                value
            )
        )
    }

    private fun chatLocally(raw: String) {
        lifecycleScope.launch {
            val response = withContext(Dispatchers.IO) {
                val contextText = currentAssistantContextText()
                val prompt = "Contexto local:\n$contextText\nPedido del usuario: $raw\nRespondé en español, breve y accionable. No uses red."
                llmAdapter.generateRaw(
                    prompt = prompt,
                    maxTokens = 160,
                    systemPrompt = "Sos un asistente DJ local. Respondé solo en español y no inventes acciones externas."
                )
            }
            appendMessage(
                DjAssistantMessageKind.ASSISTANT,
                response?.takeIf(String::isNotBlank) ?: getString(R.string.dj_assistant_chat_offline)
            )
        }
    }

    private fun executeVoice(command: DjVoiceCommands.Command, raw: String) {
        if (command is DjVoiceCommands.Command.PlayQuery) {
            playAssistantQuery(command.query)
            return
        }
        val label: String
        when (command) {
            DjVoiceCommands.Command.PlayPause -> {
                if (MusicPlayerRemote.isPlaying) MusicPlayerRemote.pauseSong() else MusicPlayerRemote.resumePlaying()
                label = "play/pausa"
            }
            DjVoiceCommands.Command.Pause -> {
                MusicPlayerRemote.pauseSong()
                label = "pausa"
            }
            DjVoiceCommands.Command.Resume -> {
                MusicPlayerRemote.resumePlaying()
                label = "reanudar"
            }
            DjVoiceCommands.Command.Next -> {
                MusicPlayerRemote.playNextSong()
                label = "siguiente"
            }
            DjVoiceCommands.Command.Previous -> {
                MusicPlayerRemote.playPreviousSong()
                label = "anterior"
            }
            DjVoiceCommands.Command.VolumeUp -> {
                adjustVolume(AudioManager.ADJUST_RAISE)
                label = "subir volumen"
            }
            DjVoiceCommands.Command.VolumeDown -> {
                adjustVolume(AudioManager.ADJUST_LOWER)
                label = "bajar volumen"
            }
            is DjVoiceCommands.Command.VolumeSet -> {
                setVolume(command.percent)
                label = "volumen ${command.percent}%"
            }
            DjVoiceCommands.Command.ShuffleToggle -> {
                MusicPlayerRemote.toggleShuffleMode()
                label = "aleatorio"
            }
            DjVoiceCommands.Command.RepeatToggle -> {
                MusicPlayerRemote.cycleRepeatMode()
                label = "repetir"
            }
            DjVoiceCommands.Command.NowPlaying -> {
                val song = currentSong()
                label = if (song == null || song.isVaultContent(this)) "reproduciendo" else "${song.title} — ${song.artistName}"
            }
            DjVoiceCommands.Command.OpenVault -> {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_VAULT, true))
                label = "abrir el baúl"
            }
            DjVoiceCommands.Command.MoreEnergy,
            DjVoiceCommands.Command.CalmDown,
            DjVoiceCommands.Command.ChangeVibe -> {
                currentRules = DjIaEngine.applyLiveCommand(currentRules, raw)
                label = raw
            }
            DjVoiceCommands.Command.NextBlock -> {
                startActivity(Intent(this, DjSessionActivity::class.java))
                label = "siguiente bloque"
            }
            else -> label = raw
        }
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_voice_applied, label))
    }

    private fun playAssistantQuery(query: String) {
        if (query.isBlank()) return
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_session_voice_searching, query))
        lifecycleScope.launch {
            try {
                val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
                val matches = withContext(Dispatchers.IO) {
                    songRepository.songs(query).filterNot {
                        it.isVaultContent(this@DjAssistantActivity) && !vaultUnlocked
                    }
                }
                if (matches.isEmpty()) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_session_voice_not_found, query))
                    return@launch
                }
                MusicPlayerRemote.openQueue(matches, 0, true)
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_session_voice_playing, matches.first().title)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun adjustVolume(direction: Int) {
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
    }

    private fun setVolume(percent: Int) {
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (max * percent / 100f).roundToInt().coerceIn(0, max)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun confirmMetadataChange(field: DjAssistantMetadataField, value: String) {
        if (value.isBlank()) return
        val song = currentSong()
        if (song == null) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_no_current_song))
            return
        }
        if (song.isVaultContent(this) || song.data.isBlank()) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_vault_blocked))
            return
        }
        val label = getString(
            if (field == DjAssistantMetadataField.GENRE) R.string.dj_assistant_metadata_genre else R.string.dj_assistant_metadata_artist
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_assistant_metadata_apply)
            .setMessage(getString(R.string.dj_assistant_metadata_confirm, "$label: $value"))
            .setPositiveButton(R.string.dj_assistant_metadata_apply) { _, _ -> writeMetadata(song, field, value) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun writeMetadata(song: Song, field: DjAssistantMetadataField, value: String) {
        lifecycleScope.launch {
            try {
                val key = if (field == DjAssistantMetadataField.GENRE) FieldKey.GENRE else FieldKey.ARTIST
                val success = withContext(Dispatchers.IO) {
                    TagWriter.writeTagsToFiles(
                        this@DjAssistantActivity,
                        AudioTagInfo(
                            filePaths = listOf(song.data),
                            fieldKeyValueMap = mapOf(key to value),
                            artworkInfo = null
                        )
                    )
                }
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(if (success) R.string.dj_assistant_metadata_saved else R.string.dj_assistant_metadata_error)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_metadata_error))
            }
        }
    }

    private fun showPlaylistPrompt() {
        val input = EditText(this).apply {
            hint = getString(R.string.dj_assistant_prompt_hint)
            setSingleLine(false)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_assistant_prompt_title)
            .setView(input)
            .setPositiveButton(R.string.dj_assistant_create) { _, _ ->
                val prompt = input.text?.toString()?.trim().orEmpty()
                if (prompt.isNotBlank()) startPlaylist("crea playlist para $prompt")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun executeContextualCommand(command: DjContextualCommand) {
        when (command) {
            is DjContextualCommand.CreatePlaylist -> startPlaylist(command.prompt, command)
            is DjContextualCommand.PlayArtists -> {
                lifecycleScope.launch {
                    try {
                        val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
                        val input = withContext(Dispatchers.IO) {
                            val songs = songRepository.songs().filterNot {
                                it.isVaultContent(this@DjAssistantActivity) && !vaultUnlocked
                            }
                            val features = audioFeaturesDao.getAll().associate { entity ->
                                entity.songId to DjContextualLibraryPlanner.Features(entity.genre, entity.mood)
                            }
                            songs to features
                        }
                        val result = DjContextualLibraryPlanner.select(command, input.first, input.second)
                        if (result.songs.isEmpty()) {
                            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_not_found))
                            return@launch
                        }
                        MusicPlayerRemote.openQueue(result.songs, 0, true)
                        appendMessage(
                            DjAssistantMessageKind.ASSISTANT,
                            getString(R.string.dj_contextual_playing, result.songs.size)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
                    }
                }
            }
        }
    }

    private fun startPlaylist(
        prompt: String,
        contextual: DjContextualCommand.CreatePlaylist? = null
    ) {
        if (activePlaylistHandle?.isActive == true) return
        val title = getString(R.string.dj_assistant_playlist_task)
        val handle = taskCenter.start(
            kind = TaskKind.DJ,
            title = title,
            detail = getString(R.string.dj_assistant_playlist_started),
            canCancel = true,
            block = { task -> runPlaylist(task, title, prompt, contextual) }
        )
        activePlaylistHandle = handle
        binding.btnCancelTask.visibility = View.VISIBLE
        binding.tvAssistantStatus.setText(R.string.dj_assistant_thinking)
        taskNotifications.showProgress(
            handle.id,
            title,
            getString(R.string.dj_assistant_playlist_started),
            openClass = DjAssistantActivity::class.java
        )
    }

    private suspend fun runPlaylist(
        handle: TaskHandle,
        title: String,
        prompt: String,
        contextual: DjContextualCommand.CreatePlaylist?
    ) {
        try {
            handle.updateProgress(0.05f, getString(R.string.dj_assistant_playlist_progress))
            taskNotifications.showProgress(handle.id, title, getString(R.string.dj_assistant_playlist_progress), openClass = DjAssistantActivity::class.java)
            val now = System.currentTimeMillis()
            val input = withContext(Dispatchers.IO) {
                val songs = songRepository.songs().filterNot { it.isVaultContent(this@DjAssistantActivity) }
                val features = audioFeaturesDao.getAll().associate { entity ->
                    entity.songId to entity.toMixFeatures()
                }
                val events = statsRepository.getEvents(now - 30L * 24 * 60 * 60 * 1000, now, includeVault = false)
                Triple(songs, features, events.groupingBy { it.songId }.eachCount())
            }
            handle.updateProgress(0.35f, getString(R.string.dj_assistant_playlist_progress))
            val parsed = DjFreeTextParser.parse(prompt)
            val rules = parsed?.rules ?: currentRules
            val mix = if (contextual != null) {
                val selection = DjContextualLibraryPlanner.select(
                    contextual,
                    input.first,
                    input.second.mapValues { (_, features) ->
                        DjContextualLibraryPlanner.Features(features.genre, features.mood)
                    }
                )
                DjIaEngine.MixResult(
                    songs = selection.songs,
                    title = prompt.take(60),
                    totalMinutes = (selection.songs.sumOf { it.duration } / 60_000L).toInt(),
                    skippedByRule = 0
                )
            } else {
                withContext(Dispatchers.IO) {
                    DjIaEngine.buildMix(
                        candidates = input.first,
                        rules = rules,
                        featuresBySongId = input.second,
                        playCountBySongId = input.third
                    )
                }
            }
            if (mix.songs.isEmpty()) throw IllegalStateException(getString(R.string.dj_assistant_playlist_empty))
            handle.updateProgress(0.75f, getString(R.string.dj_assistant_playlist_progress))
            val choice = withContext(Dispatchers.Main) { confirmPlaylist(mix.songs.size) }
            val playlistName = getString(R.string.dj_assistant_playlist_name, prompt.take(60))
            val detail = when (choice) {
                PlaylistChoice.CANCEL -> throw TaskCancelledException(getString(R.string.dj_assistant_playlist_cancelled))
                PlaylistChoice.SHARE -> {
                    withContext(Dispatchers.Main) { shareMixText(playlistName, mix) }
                    getString(R.string.dj_assistant_playlist_shared, mix.songs.size)
                }
                PlaylistChoice.SAVE -> {
                    val playlistId = withContext(Dispatchers.IO) {
                        repository.createPlaylist(SmartMixPlaylistBuilder.buildPlaylistEntity(playlistName, mix))
                    }
                    val songEntities = SmartMixPlaylistBuilder.buildSongEntities(mix.songs, playlistId)
                    withContext(Dispatchers.IO) { repository.insertSongs(songEntities) }
                    getString(R.string.dj_assistant_playlist_saved, songEntities.size)
                }
            }
            handle.complete(detail)
            taskNotifications.showResult(handle.id, title, detail, DjAssistantActivity::class.java)
            taskResultRecorder.record(AppActivityKind.TASK_COMPLETED, title, detail)
            appendMessage(DjAssistantMessageKind.ASSISTANT, detail)
        } catch (e: CancellationException) {
            val detail = getString(R.string.dj_assistant_playlist_cancelled)
            taskNotifications.showResult(handle.id, title, detail, DjAssistantActivity::class.java)
            taskResultRecorder.record(AppActivityKind.TASK_CANCELLED, title, detail)
            appendMessage(DjAssistantMessageKind.SYSTEM, detail)
            throw e
        } catch (e: Exception) {
            val detail = getString(R.string.dj_assistant_playlist_error)
            handle.fail(detail)
            taskNotifications.showResult(handle.id, title, detail, DjAssistantActivity::class.java)
            taskResultRecorder.record(AppActivityKind.TASK_FAILED, title, detail)
            appendMessage(DjAssistantMessageKind.ASSISTANT, detail)
        } finally {
            withContext(Dispatchers.Main) {
                if (isDestroyed) return@withContext
                activePlaylistHandle = null
                binding.btnCancelTask.visibility = View.GONE
                binding.tvAssistantStatus.setText(R.string.dj_assistant_ready)
            }
        }
    }

    private enum class PlaylistChoice { SAVE, SHARE, CANCEL }

    private suspend fun confirmPlaylist(count: Int): PlaylistChoice = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val dialog = MaterialAlertDialogBuilder(this@DjAssistantActivity)
                .setTitle(R.string.dj_assistant_playlist_task)
                .setMessage(getString(R.string.dj_assistant_playlist_confirm, count))
                .setPositiveButton(R.string.dj_assistant_create) { _, _ ->
                    if (continuation.isActive) continuation.resume(PlaylistChoice.SAVE)
                }
                .setNeutralButton(R.string.dj_session_share_mix) { _, _ ->
                    if (continuation.isActive) continuation.resume(PlaylistChoice.SHARE)
                }
                .setNegativeButton(android.R.string.cancel) { _, _ ->
                    if (continuation.isActive) continuation.resume(PlaylistChoice.CANCEL)
                }
                .setOnCancelListener {
                    if (continuation.isActive) continuation.resume(PlaylistChoice.CANCEL)
                }
                .show()
            continuation.invokeOnCancellation { dialog.dismiss() }
        }
    }

    /** Smart Mix: comparte la selección como texto (nombre + canciones + duración), sin exportar archivos. */
    private fun shareMixText(name: String, mix: DjIaEngine.MixResult) {
        val songList = mix.songs.joinToString("\n") { song ->
            "• ${song.title} — ${song.artistName}"
        }
        val shareText = "$name\n\n$songList\n\n${mix.totalMinutes} min · ${mix.songs.size} canciones"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
            putExtra(Intent.EXTRA_SUBJECT, name)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.dj_session_share_mix)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.dj_assistant_playlist_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun DjAudioFeaturesEntity.toMixFeatures() = DjIaEngine.MixAudioFeatures(
        bpm = bpm,
        energy = energy,
        mood = mood,
        genre = genre,
        language = language
    )

    private fun requestVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        launchVoiceInput()
    }

    private data class StatsSnapshot(
        val count: Long,
        val minutes: Long,
        val songs: Int,
        val artists: Int,
        val genres: List<TopGenreRow>
    )

    private fun launchVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.dj_assistant_hint))
        }
        try {
            voiceInput.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.dj_session_voice_not_supported, Toast.LENGTH_SHORT).show()
        }
    }

    /* ---------- Comandos expandidos: lenguaje natural ---------- */

    private fun searchAndPlay(query: String) {
        if (query.isBlank()) return
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_session_voice_searching, query))
        lifecycleScope.launch {
            try {
                val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
                val matches = withContext(Dispatchers.IO) {
                    songRepository.songs(query).filterNot {
                        it.isVaultContent(this@DjAssistantActivity) && !vaultUnlocked
                    }
                }
                if (matches.isEmpty()) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_session_voice_not_found, query))
                    return@launch
                }
                MusicPlayerRemote.openQueue(matches, 0, true)
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_session_voice_playing, matches.first().title)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun playArtistCommand(artist: String, limit: Int) {
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_searching_artist, artist))
        lifecycleScope.launch {
            try {
                val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
                val matches = withContext(Dispatchers.IO) {
                    songRepository.songs()
                        .filter { song ->
                            song.artistName.contains(artist, ignoreCase = true) ||
                                song.albumName.contains(artist, ignoreCase = true)
                        }
                        .filterNot { it.isVaultContent(this@DjAssistantActivity) && !vaultUnlocked }
                        .take(limit)
                }
                if (matches.isEmpty()) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_not_found))
                    return@launch
                }
                MusicPlayerRemote.openQueue(matches, 0, true)
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_contextual_playing, matches.size)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun listUserPlaylists() {
        lifecycleScope.launch {
            try {
                val playlists = withContext(Dispatchers.IO) { repository.fetchPlaylists() }
                val text = if (playlists.isEmpty()) {
                    getString(R.string.dj_assistant_no_playlists)
                } else {
                    playlists.joinToString("\n") { "• ${it.playlistName}" }
                        .let { getString(R.string.dj_assistant_playlist_list, it) }
                }
                appendMessage(DjAssistantMessageKind.ASSISTANT, text)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_chat_error))
            }
        }
    }

    private fun openPlaylistByName(name: String) {
        lifecycleScope.launch {
            try {
                val playlists = withContext(Dispatchers.IO) { repository.fetchPlaylists() }
                val target = playlists.firstOrNull {
                    it.playlistName.equals(name, ignoreCase = true)
                } ?: playlists.firstOrNull {
                    it.playlistName.contains(name, ignoreCase = true)
                }
                if (target == null) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_playlist_not_found, name))
                    return@launch
                }
                val songs = withContext(Dispatchers.IO) {
                    val playlist = repository.playlist(target.playListId)
                    repository.getPlaylistSongs(playlist)
                }
                if (songs.isEmpty()) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_playlist_empty_name, target.playlistName))
                    return@launch
                }
                MusicPlayerRemote.openQueue(songs, 0, true)
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_assistant_playlist_opened, target.playlistName, songs.size)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun confirmDeletePlaylist(name: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_assistant_delete_playlist_title)
            .setMessage(getString(R.string.dj_assistant_delete_playlist_confirm, name))
            .setPositiveButton(R.string.dj_assistant_delete) { _, _ -> deletePlaylistByName(name) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deletePlaylistByName(name: String) {
        lifecycleScope.launch {
            try {
                val playlists = withContext(Dispatchers.IO) { repository.fetchPlaylists() }
                val target = playlists.firstOrNull {
                    it.playlistName.equals(name, ignoreCase = true)
                } ?: playlists.firstOrNull {
                    it.playlistName.contains(name, ignoreCase = true)
                }
                if (target == null) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_playlist_not_found, name))
                    return@launch
                }
                withContext(Dispatchers.IO) { repository.deleteRoomPlaylist(listOf(target)) }
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_assistant_playlist_deleted, target.playlistName)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun renamePlaylist(oldName: String, newName: String) {
        lifecycleScope.launch {
            try {
                val playlists = withContext(Dispatchers.IO) { repository.fetchPlaylists() }
                val target = playlists.firstOrNull {
                    it.playlistName.equals(oldName, ignoreCase = true)
                } ?: playlists.firstOrNull {
                    it.playlistName.contains(oldName, ignoreCase = true)
                }
                if (target == null) {
                    appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_playlist_not_found, oldName))
                    return@launch
                }
                withContext(Dispatchers.IO) { repository.renameRoomPlaylist(target.playListId, newName) }
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_assistant_playlist_renamed, target.playlistName, newName)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun toggleCurrentFavorite() {
        val song = currentSong()
        if (song == null || song == Song.emptySong) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_no_current_song))
            return
        }
        if (song.isVaultContent(this)) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_vault_blocked))
            return
        }
        lifecycleScope.launch {
            try {
                val wasFavorite = withContext(Dispatchers.IO) { MusicUtil.isFavorite(song) }
                withContext(Dispatchers.IO) { MusicUtil.toggleFavorite(song) }
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(
                        if (wasFavorite) R.string.dj_assistant_favorite_removed else R.string.dj_assistant_favorite_added,
                        song.title
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun showQueue() {
        val queue = runCatching { MusicPlayerRemote.playingQueue }.getOrNull().orEmpty()
        if (queue.isEmpty()) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_queue_empty))
            return
        }
        val current = runCatching { MusicPlayerRemote.currentSong }.getOrNull()
        val lines = queue.take(10).map { song ->
            val marker = if (current != null && song.id == current.id) "▶" else "•"
            "$marker ${song.title} — ${song.artistName}"
        }
        val suffix = if (queue.size > 10) getString(R.string.dj_assistant_queue_more, queue.size - 10) else ""
        appendMessage(
            DjAssistantMessageKind.ASSISTANT,
            getString(R.string.dj_assistant_queue_list, lines.joinToString("\n"), suffix)
        )
    }

    private fun confirmClearQueue() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_assistant_clear_queue_title)
            .setMessage(R.string.dj_assistant_clear_queue_confirm)
            .setPositiveButton(R.string.dj_assistant_clear) { _, _ ->
                MusicPlayerRemote.clearQueue()
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_queue_cleared))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showStatsPeriod(period: DjStatsPeriod) {
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                val (from, label) = when (period) {
                    DjStatsPeriod.TODAY -> {
                        val cal = java.util.Calendar.getInstance()
                        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                        cal.set(java.util.Calendar.MINUTE, 0)
                        cal.set(java.util.Calendar.SECOND, 0)
                        cal.set(java.util.Calendar.MILLISECOND, 0)
                        cal.timeInMillis to getString(R.string.dj_stats_today)
                    }
                    DjStatsPeriod.WEEK -> {
                        val cal = java.util.Calendar.getInstance()
                        cal.add(java.util.Calendar.DAY_OF_YEAR, -7)
                        cal.timeInMillis to getString(R.string.dj_stats_week)
                    }
                    DjStatsPeriod.MONTH -> {
                        val cal = java.util.Calendar.getInstance()
                        cal.add(java.util.Calendar.DAY_OF_YEAR, -30)
                        cal.timeInMillis to getString(R.string.dj_stats_month)
                    }
                    DjStatsPeriod.YEAR -> {
                        val cal = java.util.Calendar.getInstance()
                        cal.add(java.util.Calendar.DAY_OF_YEAR, -365)
                        cal.timeInMillis to getString(R.string.dj_stats_year)
                    }
                    DjStatsPeriod.ALL -> 0L to getString(R.string.dj_stats_all)
                }
                val result = withContext(Dispatchers.IO) {
                    val count = statsRepository.countEvents(from, now, includeVault = false)
                    val minutes = statsRepository.totalMinutes(from, now, includeVault = false)
                    val songs = statsRepository.distinctSongs(from, now, includeVault = false)
                    Triple(count, minutes, songs)
                }
                appendMessage(
                    DjAssistantMessageKind.ASSISTANT,
                    getString(R.string.dj_assistant_stats_period, label, result.first, result.second, result.third)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_chat_error))
            }
        }
    }

    private fun showTopArtists() {
        showTopGeneric(topType = "artists")
    }

    private fun showTopSongs() {
        showTopGeneric(topType = "songs")
    }

    private fun showTopGenres() {
        showTopGeneric(topType = "genres")
    }

    private fun showTopGeneric(topType: String) {
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                val from = now - 30L * 24 * 60 * 60 * 1000
                val text = withContext(Dispatchers.IO) {
                    when (topType) {
                        "genres" -> {
                            val genres = statsRepository.topGenres(from, now, 5, includeVault = false)
                            if (genres.isEmpty()) getString(R.string.dj_assistant_no_stats)
                            else genres.joinToString("\n") { "${it.genre} (${it.plays})" }
                                .let { getString(R.string.dj_assistant_top_genres, it) }
                        }
                        "artists" -> {
                            val events = statsRepository.getEvents(from, now, includeVault = false)
                            val top = events.groupingBy { it.artist }.eachCount()
                                .toList().sortedByDescending { it.second }.take(5)
                            if (top.isEmpty()) getString(R.string.dj_assistant_no_stats)
                            else top.joinToString("\n") { "${it.first} (${it.second})" }
                                .let { getString(R.string.dj_assistant_top_artists, it) }
                        }
                        else -> {
                            val events = statsRepository.getEvents(from, now, includeVault = false)
                            val top = events.groupingBy { it.title }.eachCount()
                                .toList().sortedByDescending { it.second }.take(5)
                            if (top.isEmpty()) getString(R.string.dj_assistant_no_stats)
                            else top.joinToString("\n") { "${it.first} (${it.second})" }
                                .let { getString(R.string.dj_assistant_top_songs, it) }
                        }
                    }
                }
                appendMessage(DjAssistantMessageKind.ASSISTANT, text)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_chat_error))
            }
        }
    }

    private fun confirmRenameCurrent(newName: String) {
        val song = currentSong()
        if (song == null || song == Song.emptySong) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_no_current_song))
            return
        }
        if (song.isVaultContent(this) || song.data.isBlank()) {
            appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_vault_blocked))
            return
        }
        lifecycleScope.launch {
            val previews = withContext(Dispatchers.IO) {
                runCatching { renameService.preview(listOf(song), newName) }.getOrNull()
            }
            if (!isDestroyed && previews != null) {
                val preview = previews.firstOrNull()
                when {
                    preview == null -> appendMessage(
                        DjAssistantMessageKind.ASSISTANT,
                        getString(R.string.dj_contextual_error)
                    )
                    preview.status !is RenameStatus.Ok -> appendMessage(
                        DjAssistantMessageKind.ASSISTANT,
                        getString(R.string.dj_assistant_rename_blocked, (preview.status as? RenameStatus.Error)?.reason
                            ?: (preview.status as? RenameStatus.SkipCollision)?.reason
                            ?: (preview.status as? RenameStatus.SkipVault)?.reason
                            ?: (preview.status as? RenameStatus.SkipReadonly)?.reason
                            ?: (preview.status as? RenameStatus.SkipSameName)?.reason
                            ?: preview.status.javaClass.simpleName)
                    )
                    else -> MaterialAlertDialogBuilder(this@DjAssistantActivity)
                        .setTitle(R.string.dj_assistant_rename_title)
                        .setMessage(getString(R.string.dj_assistant_rename_confirm, preview.currentFileName, preview.newFileName))
                        .setPositiveButton(R.string.action_rename) { _, _ -> applyRename(preview) }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
        }
    }

    private fun applyRename(preview: code.name.monkey.retromusic.repository.RenamePreview) {
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { renameService.apply(listOf(preview)) }
                val message = if (result.applied.isNotEmpty()) {
                    getString(R.string.dj_assistant_rename_done, preview.newFileName)
                } else {
                    getString(R.string.dj_contextual_error)
                }
                appendMessage(DjAssistantMessageKind.ASSISTANT, message)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_contextual_error))
            }
        }
    }

    private fun showHelp() {
        appendMessage(DjAssistantMessageKind.ASSISTANT, getString(R.string.dj_assistant_help_text))
    }

    private fun setShuffle(enabled: Boolean) {
        val mode = if (enabled) MusicService.SHUFFLE_MODE_SHUFFLE else MusicService.SHUFFLE_MODE_NONE
        MusicPlayerRemote.setShuffleMode(mode)
        appendMessage(
            DjAssistantMessageKind.ASSISTANT,
            getString(if (enabled) R.string.dj_assistant_shuffle_on else R.string.dj_assistant_shuffle_off)
        )
    }

    private fun setRepeat(mode: DjRepeatMode) {
        val serviceMode = when (mode) {
            DjRepeatMode.OFF -> MusicService.REPEAT_MODE_NONE
            DjRepeatMode.ALL -> MusicService.REPEAT_MODE_ALL
            DjRepeatMode.ONE -> MusicService.REPEAT_MODE_THIS
        }
        MusicPlayerRemote.setRepeatMode(serviceMode)
        appendMessage(
            DjAssistantMessageKind.ASSISTANT,
            getString(
                when (mode) {
                    DjRepeatMode.OFF -> R.string.dj_assistant_repeat_off
                    DjRepeatMode.ALL -> R.string.dj_assistant_repeat_all
                    DjRepeatMode.ONE -> R.string.dj_assistant_repeat_one
                }
            )
        )
    }

    override fun finish() {
        super.finish()
        djScreenExit()
    }

    override fun onDestroy() {
        ttsEngine.stop()
        super.onDestroy()
    }
}
