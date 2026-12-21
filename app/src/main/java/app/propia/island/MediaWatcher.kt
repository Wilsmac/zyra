package app.propia.island

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/** Sigue las sesiones de música activas y las publica como evento "media" de la isla. */
class MediaWatcher(
    private val svc: IslandListenerService,
    private val ctl: IslandController
) {
    private val msm = svc.getSystemService(MediaSessionManager::class.java)
    private val cn = ComponentName(svc, IslandListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val tracked = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        bind(list ?: emptyList())
    }

    private val drop = Runnable { ctl.remove("media") }

    fun start() {
        try {
            msm.addOnActiveSessionsChangedListener(listener, cn)
            bind(msm.getActiveSessions(cn))
        } catch (_: SecurityException) {
        }
    }

    fun stop() {
        try {
            msm.removeOnActiveSessionsChangedListener(listener)
        } catch (_: Exception) {
        }
        tracked.values.forEach { it.first.unregisterCallback(it.second) }
        tracked.clear()
        handler.removeCallbacks(drop)
    }

    private fun bind(list: List<MediaController>) {
        val tokens = list.map { it.sessionToken }.toSet()
        val iter = tracked.entries.iterator()
        while (iter.hasNext()) {
            val en = iter.next()
            if (en.key !in tokens) {
                en.value.first.unregisterCallback(en.value.second)
                iter.remove()
            }
        }
        for (mc in list) {
            if (mc.sessionToken in tracked) continue
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = update()
                override fun onMetadataChanged(metadata: MediaMetadata?) = update()
                override fun onSessionDestroyed() {
                    handler.post { update() }
                }
            }
            mc.registerCallback(cb, handler)
            tracked[mc.sessionToken] = mc to cb
        }
        update()
    }

    private fun update() {
        val excluded = Prefs.excluded(svc)
        val ctrls = tracked.values.map { it.first }.filter { it.packageName !in excluded }
        val playing = ctrls.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        val pick = playing ?: ctrls.firstOrNull {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_BUFFERING
        }
        if (pick == null) {
            handler.removeCallbacks(drop)
            ctl.remove("media")
            return
        }
        val md = pick.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val isPlaying = pick.playbackState?.state == PlaybackState.STATE_PLAYING

        ctl.post(
            IslandEvent(
                id = "media",
                kind = Kind.MEDIA,
                pkg = pick.packageName,
                title = title,
                text = artist,
                icon = art,
                appIcon = Util.appIcon(svc, pick.packageName),
                playing = isPlaying,
                onClick = pick.sessionActivity
            )
        )
        handler.removeCallbacks(drop)
        if (!isPlaying) handler.postDelayed(drop, 60_000L)
    }
}
