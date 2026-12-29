package com.chrisclark.plexbook.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlexPinDto(
    val id: Long,
    val code: String,
    val authToken: String? = null
)

@Serializable
data class PlexConnectionDto(
    val uri: String,
    val local: Boolean = false,
    val relay: Boolean = false,
    val protocol: String = "https"
)

@Serializable
data class PlexResourceDto(
    val name: String = "Plex Server",
    val provides: String = "",
    val clientIdentifier: String = "",
    val accessToken: String? = null,
    val connections: List<PlexConnectionDto> = emptyList()
)

@Serializable
data class PlexSectionsResponseDto(
    @SerialName("MediaContainer")
    val mediaContainer: PlexSectionsContainerDto = PlexSectionsContainerDto()
)

@Serializable
data class PlexSectionsContainerDto(
    @SerialName("Directory")
    val directory: List<PlexDirectoryDto> = emptyList()
)

@Serializable
data class PlexDirectoryDto(
    val key: String = "",
    val title: String = "",
    val type: String = ""
)

@Serializable
data class PlexMetadataResponseDto(
    @SerialName("MediaContainer")
    val mediaContainer: PlexMetadataContainerDto = PlexMetadataContainerDto()
)

@Serializable
data class PlexMetadataContainerDto(
    @SerialName("Metadata")
    val metadata: List<PlexMetadataDto> = emptyList()
)

@Serializable
data class PlexMetadataDto(
    val ratingKey: String = "",
    val title: String = "",
    val parentRatingKey: String? = null,
    val parentTitle: String? = null,
    val grandparentTitle: String? = null,
    val originalTitle: String? = null,
    val thumb: String? = null,
    val parentThumb: String? = null,
    val composite: String? = null,
    val playlistType: String? = null,
    val leafCount: Int = 0,
    val duration: Long = 0L,
    val addedAt: Long = 0L,
    val index: Int = 0,
    val parentIndex: Int = 0,
    @SerialName("Media")
    val media: List<PlexMediaDto> = emptyList(),
    @SerialName("Chapter")
    val chapters: List<PlexChapterDto> = emptyList()
)

@Serializable
data class PlexMediaDto(
    val container: String? = null,
    val duration: Long = 0L,
    @SerialName("Part")
    val parts: List<PlexPartDto> = emptyList()
)

@Serializable
data class PlexPartDto(
    val key: String = "",
    val duration: Long = 0L,
    val container: String? = null,
    val file: String? = null
)

@Serializable
data class PlexChapterDto(
    val id: Long? = null,
    val tag: String? = null,
    val index: Int? = null,
    val startTimeOffset: Long = 0L,
    val endTimeOffset: Long? = null
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    @SerialName("html_url")
    val htmlUrl: String = ""
)
