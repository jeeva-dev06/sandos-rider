package com.sandos.rider.domain

/** Shared Google Maps JSON styles for Midnight Cockpit (dark) and Chennai Noon (light) across Android & iOS. */
object SandosMapStyles {

    fun forTheme(dark: Boolean): String = if (dark) MIDNIGHT_COCKPIT else CHENNAI_NOON

    const val MIDNIGHT_COCKPIT: String = """[
  {"elementType": "geometry", "stylers": [{"color": "#16120f"}]},
  {"elementType": "labels.icon", "stylers": [{"visibility": "off"}]},
  {"elementType": "labels.text.fill", "stylers": [{"color": "#a89a8c"}]},
  {"elementType": "labels.text.stroke", "stylers": [{"color": "#16120f"}]},
  {"featureType": "administrative", "elementType": "geometry", "stylers": [{"color": "#3a302a"}]},
  {"featureType": "administrative.locality", "elementType": "labels.text.fill", "stylers": [{"color": "#d8c7b4"}]},
  {"featureType": "poi", "stylers": [{"visibility": "off"}]},
  {"featureType": "poi.park", "elementType": "geometry", "stylers": [{"visibility": "on"}, {"color": "#1b2119"}]},
  {"featureType": "road", "elementType": "geometry", "stylers": [{"color": "#2b241f"}]},
  {"featureType": "road", "elementType": "geometry.stroke", "stylers": [{"color": "#1d1814"}]},
  {"featureType": "road", "elementType": "labels.text.fill", "stylers": [{"color": "#8f8174"}]},
  {"featureType": "road.arterial", "elementType": "geometry", "stylers": [{"color": "#352c25"}]},
  {"featureType": "road.highway", "elementType": "geometry", "stylers": [{"color": "#4a3a2c"}]},
  {"featureType": "road.highway", "elementType": "geometry.stroke", "stylers": [{"color": "#24190f"}]},
  {"featureType": "road.highway", "elementType": "labels.text.fill", "stylers": [{"color": "#e0b48a"}]},
  {"featureType": "road.local", "elementType": "labels", "stylers": [{"visibility": "off"}]},
  {"featureType": "transit", "stylers": [{"visibility": "off"}]},
  {"featureType": "water", "elementType": "geometry", "stylers": [{"color": "#0d1418"}]},
  {"featureType": "water", "elementType": "labels.text.fill", "stylers": [{"color": "#4e6470"}]}
]"""

    const val CHENNAI_NOON: String = """[
  {"elementType": "geometry", "stylers": [{"color": "#f7f2ea"}]},
  {"elementType": "labels.icon", "stylers": [{"visibility": "off"}]},
  {"elementType": "labels.text.fill", "stylers": [{"color": "#5c5147"}]},
  {"elementType": "labels.text.stroke", "stylers": [{"color": "#fbf8f3"}]},
  {"featureType": "administrative", "elementType": "geometry", "stylers": [{"color": "#d9cfc2"}]},
  {"featureType": "administrative.locality", "elementType": "labels.text.fill", "stylers": [{"color": "#3d342c"}]},
  {"featureType": "poi", "stylers": [{"visibility": "off"}]},
  {"featureType": "poi.park", "elementType": "geometry", "stylers": [{"visibility": "on"}, {"color": "#e3ecd6"}]},
  {"featureType": "road", "elementType": "geometry", "stylers": [{"color": "#ffffff"}]},
  {"featureType": "road", "elementType": "geometry.stroke", "stylers": [{"color": "#e8ded2"}]},
  {"featureType": "road", "elementType": "labels.text.fill", "stylers": [{"color": "#7a6d60"}]},
  {"featureType": "road.arterial", "elementType": "geometry", "stylers": [{"color": "#fffaf3"}]},
  {"featureType": "road.highway", "elementType": "geometry", "stylers": [{"color": "#ffe2c2"}]},
  {"featureType": "road.highway", "elementType": "geometry.stroke", "stylers": [{"color": "#f2c79c"}]},
  {"featureType": "road.highway", "elementType": "labels.text.fill", "stylers": [{"color": "#8a4b1c"}]},
  {"featureType": "road.local", "elementType": "labels", "stylers": [{"visibility": "off"}]},
  {"featureType": "transit", "stylers": [{"visibility": "off"}]},
  {"featureType": "water", "elementType": "geometry", "stylers": [{"color": "#bfdbe6"}]},
  {"featureType": "water", "elementType": "labels.text.fill", "stylers": [{"color": "#4f7685"}]}
]"""
}
