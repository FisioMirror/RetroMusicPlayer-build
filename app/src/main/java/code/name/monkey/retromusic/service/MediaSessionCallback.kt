/*
 * Copyright (c) 2019 Hemanth Savarala.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 *  the Free Software Foundation either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */

package code.name.monkey.retromusic.service

import android.os.Bundle
import android.provider.MediaStore
import android.support.v4.media.session.MediaSessionCompat
import code.name.monkey.retromusic.auto.AutoMediaIDHelper
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.helper.MusicPlayerRemote.cycleRepeatMode
import code.name.monkey.retromusic.helper.ShuffleHelper.makeShuffleList
import code.name.monkey.retromusic.model.Album
import code.name.monkey.retromusic.model.Artist
import code.name.monkey.retromusic.model.Playlist
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.playerlook.notification.LookSessionActions
import code.name.monkey.retromusic.repository.*
import code.name.monkey.retromusic.service.MusicService.Companion.CYCLE_REPEAT
import code.name.monkey.retromusic.service.MusicService.Companion.TOGGLE_FAVORITE
import code.name.monkey.retromusic.service.MusicService.Companion.TOGGLE_SHUFFLE
import code.name.monkey.retromusic.service.voice.VoiceSearchQuery
import code.name.monkey.retromusic.service.voice.VoiceSearchRanker
import code.name.monkey.retromusic.util.MusicUtil
import code.name.monkey.retromusic.util.logD
import code.name.monkey.retromusic.util.logE
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val MAX_VOICE_RESULTS = 50

// Extras de voz no expuestos como constantes públicas en MediaStore (Android Auto/Asistente
// los envían con estas claves de Intent).
private const val EXTRA_MEDIA_GENRE = "android.intent.extra.media_genre"
private const val EXTRA_MEDIA_PLAYLIST = "android.intent.extra.media_playlist"

/**
 * Created by hemanths on 2019-08-01.
 */

class MediaSessionCallback(
    private val musicService: MusicService,
) : MediaSessionCompat.Callback(), KoinComponent {

    private val songRepository by inject<SongRepository>()
    private val albumRepository by inject<AlbumRepository>()
    private val artistRepository by inject<ArtistRepository>()
    private val genreRepository by inject<GenreRepository>()
    private val playlistRepository by inject<PlaylistRepository>()
    private val topPlayedRepository by inject<TopPlayedRepository>()

    override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
        super.onPlayFromMediaId(mediaId, extras)
        val musicId = AutoMediaIDHelper.extractMusicID(mediaId!!)
        logD("Music Id $musicId")
        val itemId = musicId?.toLong() ?: -1
        val songs: ArrayList<Song> = ArrayList()
        when (val category = AutoMediaIDHelper.extractCategory(mediaId)) {
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_ALBUM -> {
                val album: Album = albumRepository.album(itemId)
                songs.addAll(album.songs)
                musicService.openQueue(songs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_ARTIST -> {
                val artist: Artist = artistRepository.artist(itemId)
                songs.addAll(artist.songs)
                musicService.openQueue(songs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_ALBUM_ARTIST -> {
                val artist: Artist =
                    artistRepository.albumArtist(albumRepository.album(itemId).albumArtist!!)
                songs.addAll(artist.songs)
                musicService.openQueue(songs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_PLAYLIST -> {
                val playlist: Playlist = playlistRepository.playlist(itemId)
                songs.addAll(playlist.getSongs())
                musicService.openQueue(songs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_GENRE -> {
                songs.addAll(genreRepository.songs(itemId))
                musicService.openQueue(songs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_SHUFFLE -> {
                val allSongs = songRepository.songs().toMutableList()
                makeShuffleList(allSongs, -1)
                musicService.openQueue(allSongs, 0, true)
            }
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_HISTORY,
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_SUGGESTIONS,
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_TOP_TRACKS,
            AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_QUEUE,
            -> {
                val tracks: List<Song> = when (category) {
                    AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_HISTORY -> topPlayedRepository.recentlyPlayedTracks()
                    AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_SUGGESTIONS -> topPlayedRepository.recentlyPlayedTracks()
                    AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_TOP_TRACKS -> topPlayedRepository.recentlyPlayedTracks()
                    else -> musicService.playingQueue
                }
                songs.addAll(tracks)
                var songIndex = MusicUtil.indexOfSongInList(tracks, itemId)
                if (songIndex == -1) {
                    songIndex = 0
                }
                musicService.openQueue(songs, songIndex, true)
            }
        }
        musicService.play()
    }

    override fun onPlayFromSearch(query: String?, extras: Bundle?) {
        // Búsqueda por voz (Android Auto / Asistente): parser puro VoiceSearchQuery combina
        // el foco estructurado de Android con el texto libre ("poné X de Y", "álbum Z", etc.).
        val search = VoiceSearchQuery.parse(
            query = query,
            focus = voiceFocus(extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS)),
            extraTitle = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE),
            extraArtist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
            extraAlbum = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
            extraGenre = extras?.getString(EXTRA_MEDIA_GENRE),
            extraPlaylist = extras?.getString(EXTRA_MEDIA_PLAYLIST)
        )
        val songs = ArrayList<Song>()
        if (search.isGeneric) {
            // Pedido genérico ("poné música"): toda la biblioteca.
            songs.addAll(songRepository.songs())
        } else {
            songs.addAll(resolveVoiceSearch(search))
        }

        if (songs.isEmpty()) {
            // Sin coincidencias por foco: último recurso, búsqueda textual por título.
            query?.takeIf { it.isNotBlank() }?.let {
                songs.addAll(songRepository.songs(it))
            }
        }
        if (search.shuffle && songs.size > 1) {
            makeShuffleList(songs, -1)
        }

        if (songs.isEmpty()) {
            logD("Búsqueda por voz sin resultados: query=$query")
            return
        }
        musicService.openQueue(songs, 0, true)
        musicService.play()
    }

    private fun voiceFocus(mediaFocus: String?): VoiceSearchQuery.Focus = when (mediaFocus) {
        MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE,
        MediaStore.Audio.Artists.CONTENT_TYPE -> VoiceSearchQuery.Focus.ARTIST
        MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE,
        MediaStore.Audio.Albums.CONTENT_TYPE -> VoiceSearchQuery.Focus.ALBUM
        MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE,
        MediaStore.Audio.Genres.CONTENT_TYPE -> VoiceSearchQuery.Focus.GENRE
        MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE,
        MediaStore.Audio.Playlists.CONTENT_TYPE -> VoiceSearchQuery.Focus.PLAYLIST
        MediaStore.Audio.Media.ENTRY_CONTENT_TYPE,
        MediaStore.Audio.Media.CONTENT_TYPE -> VoiceSearchQuery.Focus.SONG
        else -> VoiceSearchQuery.Focus.ANY
    }

    private fun resolveVoiceSearch(search: VoiceSearchQuery): List<Song> {
        val songs = mutableListOf<Song>()
        when (search.focus) {
            VoiceSearchQuery.Focus.ARTIST -> {
                val artistName = search.artist ?: search.text
                if (artistName.isNotBlank()) {
                    artistRepository.artists(artistName).forEach { songs.addAll(it.songs) }
                }
            }
            VoiceSearchQuery.Focus.ALBUM -> {
                val albumName = search.album ?: search.text
                if (albumName.isNotBlank()) {
                    albumRepository.albums(albumName).forEach { songs.addAll(it.songs) }
                }
            }
            VoiceSearchQuery.Focus.GENRE -> {
                val genreName = search.genre ?: search.text
                if (genreName.isNotBlank()) {
                    genreRepository.genres(genreName).forEach { genre ->
                        songs.addAll(genreRepository.songs(genre.id))
                    }
                }
            }
            VoiceSearchQuery.Focus.PLAYLIST -> {
                val playlistName = search.playlist ?: search.text
                if (playlistName.isNotBlank()) {
                    playlistRepository.searchPlaylist(playlistName).forEach {
                        songs.addAll(it.getSongs())
                    }
                }
            }
            VoiceSearchQuery.Focus.SONG, VoiceSearchQuery.Focus.ANY -> {
                val candidates = LinkedHashMap<Long, Song>()
                val title = search.title
                val artist = search.artist
                if (!title.isNullOrBlank()) {
                    songRepository.songs(title).forEach { candidates[it.id] = it }
                }
                if (!search.text.isNullOrBlank()) {
                    songRepository.songs(search.text).forEach { candidates[it.id] = it }
                }
                if (!artist.isNullOrBlank() && title.isNullOrBlank()) {
                    artistRepository.artists(artist).forEach { artistResult ->
                        artistResult.songs.forEach { candidates[it.id] = it }
                    }
                }
                if (candidates.isEmpty()) {
                    // La consulta SQL sólo busca por título: si el pedido combina título y
                    // artista con acentos/orden distinto, rankeamos sobre la biblioteca.
                    songRepository.songs().forEach { candidates[it.id] = it }
                }
                val ranker = VoiceSearchRanker<Song>(
                    title = { it.title },
                    artist = { it.artistName },
                    album = { it.albumName }
                )
                songs.addAll(ranker.rank(search, candidates.values.toList()).take(MAX_VOICE_RESULTS))
            }
        }
        if (songs.isEmpty() && !search.text.isNullOrBlank()) {
            val ranker = VoiceSearchRanker<Song>(
                title = { it.title },
                artist = { it.artistName },
                album = { it.albumName }
            )
            songs.addAll(ranker.rank(search, songRepository.songs()).take(MAX_VOICE_RESULTS))
        }
        return songs.distinctBy { it.id }
    }

    override fun onPrepare() {
        super.onPrepare()
        if (musicService.currentSong != Song.emptySong)
            musicService.restoreState(::onPlay)
    }

    override fun onPlay() {
        super.onPlay()
        if (musicService.currentSong != Song.emptySong) musicService.play()
    }

    override fun onPause() {
        super.onPause()
        musicService.pause()
    }

    override fun onSkipToNext() {
        super.onSkipToNext()
        musicService.playNextSong(true)
    }

    override fun onSkipToPrevious() {
        super.onSkipToPrevious()
        musicService.playPreviousSong(true)
    }

    override fun onStop() {
        super.onStop()
        musicService.quit()
    }

    override fun onSeekTo(pos: Long) {
        super.onSeekTo(pos)
        musicService.seek(pos.toInt())
    }

    override fun onCustomAction(action: String, extras: Bundle?) {
        when (action) {
            CYCLE_REPEAT -> {
                cycleRepeatMode()
                musicService.updateMediaSessionPlaybackState()
            }

            TOGGLE_SHUFFLE -> {
                musicService.toggleShuffle()
                musicService.updateMediaSessionPlaybackState()
            }
            TOGGLE_FAVORITE -> {
                musicService.toggleFavorite()
            }
            else -> {
                if (!LookSessionActions.handle(musicService, action)) {
                    logE("Unsupported action: $action")
                }
            }
        }
    }

    private fun checkAndStartPlaying(songs: ArrayList<Song>, itemId: Long) {
        var songIndex = MusicUtil.indexOfSongInList(songs, itemId)
        if (songIndex == -1) {
            songIndex = 0
        }
        openQueue(songs, songIndex)
    }

    private fun openQueue(songs: ArrayList<Song>, index: Int, startPlaying: Boolean = true) {
        MusicPlayerRemote.openQueue(songs, index, startPlaying)
    }
}