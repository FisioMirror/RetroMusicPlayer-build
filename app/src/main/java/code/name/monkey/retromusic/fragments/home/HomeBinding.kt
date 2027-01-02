package code.name.monkey.retromusic.fragments.home

import code.name.monkey.retromusic.databinding.FragmentHomeBinding

class HomeBinding(
    homeBinding: FragmentHomeBinding
) {
    val root = homeBinding.root
    val container = homeBinding.container
    val contentContainer = homeBinding.contentContainer
    val appBarLayout = homeBinding.appBarLayout
    val toolbar = homeBinding.appBarLayout.toolbar
    val bannerImage = homeBinding.imageLayout.bannerImage
    val userImage = homeBinding.imageLayout.userImage
    val lastAdded = homeBinding.homeContent.absPlaylists.lastAdded
    val topPlayed = homeBinding.homeContent.absPlaylists.topPlayed
    val actionShuffle = homeBinding.homeContent.absPlaylists.actionShuffle
    val history = homeBinding.homeContent.absPlaylists.history
    val recyclerView = homeBinding.homeContent.recyclerView
    val titleWelcome = homeBinding.imageLayout.titleWelcome
    val suggestions = homeBinding.homeContent.suggestions
    val quickIdentify = homeBinding.homeContent.quickTools.quickIdentify
    val quickDjSessions = homeBinding.homeContent.quickTools.quickDjSessions
    val quickDuplicates = homeBinding.homeContent.quickTools.quickDuplicates
    val quickStats = homeBinding.homeContent.quickTools.quickStats
    val quickActivity = homeBinding.homeContent.quickTools.quickActivity
    val quickVault = homeBinding.homeContent.quickTools.quickVault
    val quickTagTools = homeBinding.homeContent.quickTools.quickTagTools
    val quickAssistant = homeBinding.homeContent.quickTools.quickAssistant
    val quickJam = homeBinding.homeContent.quickTools.quickJam
    val quickDriveCloud = homeBinding.homeContent.quickTools.quickDriveCloud
    val quickAudioEffects = homeBinding.homeContent.quickTools.quickAudioEffects
    val quickAudioOutput = homeBinding.homeContent.quickTools.quickAudioOutput
    val quickReleaseRadar = homeBinding.homeContent.quickTools.quickReleaseRadar
}