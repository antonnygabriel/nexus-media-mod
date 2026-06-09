package com.nexus.media.client;

/** Resultado de busca do Spotify. image = capa (base64) menor; albumUri = contexto p/ tocar. */
public record SpotifyTrack(String title, String artist, String uri, String albumUri, String image) { }
