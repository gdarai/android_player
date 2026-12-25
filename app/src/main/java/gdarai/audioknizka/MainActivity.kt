package gdarai.audioknizka

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.MotionEvent
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private data class Chapter(val name: String, val uri: Uri)

    private val preferences by lazy { getSharedPreferences("player", MODE_PRIVATE) }
    private val messageHandler = Handler(Looper.getMainLooper())
    private val folderReader = Executors.newSingleThreadExecutor()
    private val hideMessage = Runnable { findViewById<TextView>(R.id.message).visibility = View.GONE }
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) openFolder(uri)
    }

    private var chapters: List<Chapter> = emptyList()
    private var folderUri: Uri? = null
    private var chapterIndex = 0
    private var positionMs = 0
    private var player: MediaPlayer? = null
    private var prepared = false
    private var seeking = false
    private var seekTargetMs = 0
    private var playOnReady = false
    private var holdButton: ImageButton? = null
    private var holdDirection = 0
    private var holdStartMs = 0L
    private var holdActive = false
    private var holdSeconds = 0
    private var seekNeedsLimitCheck = false
    private val beginChapterSeek = Runnable {
        if (holdButton != null && chapters.isNotEmpty()) {
            holdActive = true
            playOnReady = false
            positionMs = currentPosition()
            if (holdButton == null) return@Runnable
            if (prepared) {
                try {
                    player?.let { if (it.isPlaying) it.pause() }
                } catch (_: IllegalStateException) {
                    playbackFailed()
                    return@Runnable
                }
            } else if (player == null) {
                loadChapter(startPlaying = false)
            }
            updatePlayButton()
            jumpWithinChapter()
        }
    }
    private val repeatChapterSeek = object : Runnable {
        override fun run() {
            if (holdActive && holdButton != null) jumpWithinChapter()
        }
    }
    private var closeHoldPending = false
    private var closeHoldTriggered = false
    private val selectAfterHold = Runnable {
        if (closeHoldPending) {
            closeHoldPending = false
            closeHoldTriggered = true
            findViewById<ImageButton>(R.id.close).isPressed = false
            selectFolder()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        findViewById<ImageButton>(R.id.previous).apply {
            setOnClickListener { previous() }
            setOnTouchListener(chapterHoldTouchListener(-1))
        }
        findViewById<ImageButton>(R.id.next).apply {
            setOnClickListener { next() }
            setOnTouchListener(chapterHoldTouchListener(1))
        }
        findViewById<ImageButton>(R.id.play_pause).setOnClickListener { togglePlayback() }
        findViewById<ImageButton>(R.id.close).apply {
            setOnClickListener {
                positionMs = currentPosition()
                if (chapters.isNotEmpty()) savePlaylist()
                releasePlayer()
                finishAndRemoveTask()
            }
            setOnLongClickListener {
                selectFolder()
                true
            }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        closeHoldPending = true
                        closeHoldTriggered = false
                        view.isPressed = true
                        messageHandler.postDelayed(selectAfterHold, 5_000)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.x < 0 || event.x >= view.width ||
                            event.y < 0 || event.y >= view.height
                        ) {
                            cancelCloseHold()
                            view.isPressed = false
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        val shouldClose = closeHoldPending && !closeHoldTriggered
                        cancelCloseHold()
                        view.isPressed = false
                        if (shouldClose) view.performClick()
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        cancelCloseHold()
                        view.isPressed = false
                    }
                }
                true
            }
        }
        restorePlaylist()
        updatePlayButton()
    }

    private fun selectFolder() {
        folderPicker.launch(null)
    }

    private fun cancelCloseHold() {
        closeHoldPending = false
        messageHandler.removeCallbacks(selectAfterHold)
    }

    private fun chapterHoldTouchListener(direction: Int) = View.OnTouchListener { view, event ->
        val button = view as ImageButton
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelChapterHold(false)
                holdButton = button
                holdDirection = direction
                holdStartMs = SystemClock.uptimeMillis()
                button.isPressed = true
                if (chapters.isNotEmpty()) messageHandler.postDelayed(beginChapterSeek, 5_000)
            }
            MotionEvent.ACTION_MOVE -> {
                if (holdButton === button &&
                    (event.x < 0 || event.x >= button.width ||
                        event.y < 0 || event.y >= button.height)
                ) cancelChapterHold(true)
            }
            MotionEvent.ACTION_UP -> {
                if (holdButton === button) {
                    val tapped = !holdActive && SystemClock.uptimeMillis() - holdStartMs < 5_000
                    cancelChapterHold(true)
                    if (tapped) button.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelChapterHold(true)
        }
        true
    }

    private fun jumpWithinChapter() {
        val media = player ?: return
        val duration = if (prepared) {
            try {
                media.duration
            } catch (_: IllegalStateException) {
                playbackFailed()
                return
            }
        } else null
        val incrementSeconds = ChapterSeek.incrementSeconds(holdSeconds)
        val result = ChapterSeek.step(positionMs, holdDirection, duration, incrementSeconds)
        positionMs = result.positionMs
        if (duration == null && holdDirection > 0) seekNeedsLimitCheck = true
        if (duration != null && prepared && !seeking) {
            try {
                seekToSavedPosition(media)
            } catch (_: IllegalStateException) {
                playbackFailed()
                return
            }
        }
        if (result.atLimit) {
            showMessage(getString(R.string.seek_limit))
            messageHandler.removeCallbacks(repeatChapterSeek)
        } else {
            holdSeconds += incrementSeconds
            showMessage(
                getString(
                    if (holdDirection > 0) R.string.seek_forward else R.string.seek_backward,
                    holdSeconds
                )
            )
            messageHandler.postDelayed(repeatChapterSeek, 500)
        }
        savePlaylist()
    }

    private fun cancelChapterHold(resume: Boolean) {
        messageHandler.removeCallbacks(beginChapterSeek)
        messageHandler.removeCallbacks(repeatChapterSeek)
        val shouldResume = resume && holdActive && chapters.isNotEmpty() && player != null
        holdButton?.isPressed = false
        holdButton = null
        holdActive = false
        holdSeconds = 0
        if (shouldResume) {
            playOnReady = true
            if (prepared && !seeking) {
                try {
                    player?.start()
                } catch (_: IllegalStateException) {
                    playbackFailed()
                    return
                }
            }
            updatePlayButton()
            savePlaylist()
        }
    }

    private fun openFolder(uri: Uri) {
        folderReader.execute {
            val files = try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                readMp3Files(uri)
            } catch (_: SecurityException) {
                reportFolderFailure()
                return@execute
            } catch (_: IOException) {
                reportFolderFailure()
                return@execute
            } catch (_: IllegalArgumentException) {
                reportFolderFailure()
                return@execute
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setPlaylist(uri, files)
            }
        }
    }

    private fun reportFolderFailure() {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                showMessage(getString(R.string.folder_unavailable))
            }
        }
    }

    private fun setPlaylist(uri: Uri, files: List<Chapter>) {
        if (files.isEmpty()) {
            showMessage(getString(R.string.no_mp3_files))
            return
        }
        releasePlayer()
        chapters = files
        folderUri = uri
        chapterIndex = 0
        positionMs = 0
        savePlaylist()
        showMessage(getString(R.string.chapter_message, chapters.size))
        updatePlayButton()
    }

    private fun readMp3Files(treeUri: Uri): List<Chapter> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        val files = mutableListOf<Chapter>()
        contentResolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR ||
                    !name.lowercase(Locale.ROOT).endsWith(".mp3")
                ) continue
                val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                files.add(Chapter(name, documentUri))
            }
        } ?: throw IOException("Unable to read selected folder")
        return ChapterOrder.sort(files) { it.name }
    }

    private fun togglePlayback() {
        if (chapters.isEmpty()) {
            selectFolder()
            return
        }
        showChapter()
        if (player == null) {
            positionMs = ChapterSeek.rewindForPlayback(positionMs)
            loadChapter(startPlaying = true)
            savePlaylist()
        } else if (!prepared || seeking) {
            playOnReady = !playOnReady
            if (playOnReady) positionMs = ChapterSeek.rewindForPlayback(positionMs)
            savePlaylist()
            updatePlayButton()
        } else {
            val media = player ?: return
            try {
                val wasPlaying = media.isPlaying
                if (wasPlaying) {
                    media.pause()
                    playOnReady = false
                    positionMs = media.currentPosition
                } else {
                    positionMs = ChapterSeek.rewindForPlayback(media.currentPosition)
                    playOnReady = true
                    seekToSavedPosition(media)
                }
                if (wasPlaying) {
                    showMessage(
                        getString(
                            R.string.paused_position,
                            formatTime(positionMs),
                            formatTime(media.duration)
                        )
                    )
                }
                savePlaylist()
                updatePlayButton()
            } catch (_: IllegalStateException) {
                playbackFailed()
            }
        }
    }

    private fun previous() {
        if (chapters.isEmpty()) {
            selectFolder()
            return
        }
        val current = currentPosition()
        val destination = ChapterOrder.previousIndex(chapterIndex, current)
        chapterIndex = destination
        positionMs = 0
        showChapter()
        loadChapter(startPlaying = false)
        savePlaylist()
        updatePlayButton()
    }

    private fun next() {
        if (chapters.isEmpty()) {
            selectFolder()
            return
        }
        val destination = ChapterOrder.nextIndex(chapterIndex, chapters.size)
        if (destination != chapterIndex) {
            val continuePlaying = playOnReady
            chapterIndex = destination
            positionMs = 0
            showChapter()
            loadChapter(startPlaying = continuePlaying)
        } else {
            positionMs = currentPosition()
            showChapter()
        }
        savePlaylist()
    }

    private fun loadChapter(startPlaying: Boolean) {
        releasePlayer()
        playOnReady = startPlaying
        val media = MediaPlayer()
        player = media
        prepared = false
        try {
            media.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            media.setDataSource(this, chapters[chapterIndex].uri)
            media.setOnSeekCompleteListener {
                if (player !== media) return@setOnSeekCompleteListener
                try {
                    if (positionMs != seekTargetMs) {
                        seekToSavedPosition(media)
                        return@setOnSeekCompleteListener
                    }
                    seeking = false
                    if (playOnReady && !holdActive) media.start()
                    updatePlayButton()
                } catch (_: IllegalStateException) {
                    playbackFailed()
                }
            }
            media.setOnPreparedListener {
                if (player !== media) return@setOnPreparedListener
                prepared = true
                try {
                    if (seekNeedsLimitCheck &&
                        positionMs >= (media.duration - 1_000).coerceAtLeast(0)
                    ) {
                        positionMs = (media.duration - 1_000).coerceAtLeast(0)
                        messageHandler.removeCallbacks(repeatChapterSeek)
                        showMessage(getString(R.string.seek_limit))
                    }
                    val latestPosition = if (seekNeedsLimitCheck) {
                        (media.duration - 1_000).coerceAtLeast(0)
                    } else {
                        (media.duration - 1).coerceAtLeast(0)
                    }
                    seekNeedsLimitCheck = false
                    if (positionMs > 0) {
                        positionMs = positionMs.coerceAtMost(latestPosition)
                        seekToSavedPosition(media)
                    } else if (playOnReady && !holdActive) {
                        media.start()
                    }
                    updatePlayButton()
                } catch (_: IllegalStateException) {
                    playbackFailed()
                }
            }
            media.setOnCompletionListener {
                if (player !== media) return@setOnCompletionListener
                if (chapterIndex < chapters.lastIndex) {
                    chapterIndex++
                    positionMs = 0
                    showChapter()
                    loadChapter(startPlaying = true)
                    savePlaylist()
                } else {
                    positionMs = 0
                    releasePlayer()
                    savePlaylist()
                    updatePlayButton()
                }
            }
            media.setOnErrorListener { _, _, _ ->
                if (player === media) playbackFailed()
                true
            }
            media.prepareAsync()
            updatePlayButton()
        } catch (_: IOException) {
            playbackFailed()
        } catch (_: SecurityException) {
            playbackFailed(getString(R.string.file_unavailable))
        } catch (_: IllegalArgumentException) {
            playbackFailed()
        } catch (_: IllegalStateException) {
            playbackFailed()
        }
    }

    private fun currentPosition(): Int =
        if (prepared && !seeking) {
            try {
                player?.currentPosition ?: positionMs
            } catch (_: IllegalStateException) {
                playbackFailed()
                positionMs
            }
        } else positionMs

    private fun seekToSavedPosition(media: MediaPlayer) {
        seeking = true
        seekTargetMs = positionMs
        media.seekTo(positionMs.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        prepared = false
        seeking = false
        seekTargetMs = 0
        seekNeedsLimitCheck = false
        playOnReady = false
    }

    private fun playbackFailed(message: String = getString(R.string.playback_error)) {
        cancelChapterHold(false)
        releasePlayer()
        updatePlayButton()
        showMessage(message)
    }

    private fun updatePlayButton() {
        val button = findViewById<ImageButton>(R.id.play_pause)
        val playing = playOnReady
        button.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        button.setContentDescription(getString(if (playing) R.string.pause else R.string.play))
    }

    private fun showChapter() {
        showMessage(getString(R.string.active_chapter_message, chapterIndex + 1))
    }

    private fun formatTime(milliseconds: Int): String =
        String.format(Locale.getDefault(), "%d:%02d", milliseconds / 60_000, milliseconds / 1_000 % 60)

    private fun showMessage(text: String) {
        val view = findViewById<TextView>(R.id.message)
        view.text = text
        view.visibility = View.VISIBLE
        messageHandler.removeCallbacks(hideMessage)
        messageHandler.postDelayed(hideMessage, 5_000)
    }

    private fun savePlaylist() {
        val files = JSONArray()
        chapters.forEach { chapter ->
            files.put(JSONObject().put("name", chapter.name).put("uri", chapter.uri.toString()))
        }
        val state = JSONObject()
            .put("folder", folderUri?.toString())
            .put("files", files)
            .put("index", chapterIndex)
            .put("position", positionMs)
        preferences.edit().putString("playlist", state.toString()).apply()
    }

    private fun restorePlaylist() {
        val saved = preferences.getString("playlist", null) ?: return
        try {
            val state = JSONObject(saved)
            val tree = Uri.parse(state.getString("folder"))
            if (contentResolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) {
                throw SecurityException("Folder access expired")
            }
            val files = state.getJSONArray("files")
            val restored = (0 until files.length()).map { index ->
                val file = files.getJSONObject(index)
                Chapter(file.getString("name"), Uri.parse(file.getString("uri")))
            }
            val index = state.getInt("index")
            if (restored.isEmpty() || index !in restored.indices) throw JSONException("Invalid playlist")
            val position = state.getInt("position").coerceAtLeast(0)
            folderUri = tree
            chapters = restored
            chapterIndex = index
            positionMs = position
        } catch (_: JSONException) {
            preferences.edit().remove("playlist").apply()
            showMessage(getString(R.string.folder_unavailable))
        } catch (_: SecurityException) {
            preferences.edit().remove("playlist").apply()
            showMessage(getString(R.string.folder_unavailable))
        } catch (_: IllegalArgumentException) {
            preferences.edit().remove("playlist").apply()
            showMessage(getString(R.string.folder_unavailable))
        }
    }

    override fun onStop() {
        super.onStop()
        cancelChapterHold(false)
        cancelCloseHold()
        findViewById<ImageButton>(R.id.close).isPressed = false
        playOnReady = false
        if (prepared) {
            try {
                player?.let {
                    if (it.isPlaying) it.pause()
                    if (!seeking) positionMs = it.currentPosition
                }
            } catch (_: IllegalStateException) {
                playbackFailed()
            }
        }
        updatePlayButton()
        if (chapters.isNotEmpty()) savePlaylist()
    }

    override fun onDestroy() {
        cancelChapterHold(false)
        cancelCloseHold()
        folderReader.shutdownNow()
        messageHandler.removeCallbacks(hideMessage)
        releasePlayer()
        super.onDestroy()
    }
}
