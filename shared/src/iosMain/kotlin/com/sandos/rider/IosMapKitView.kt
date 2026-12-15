package com.sandos.rider

import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.ui.components.TacticalStopMarker
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCoordinateRegionMake
import platform.MapKit.MKCoordinateSpanMake
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKPolyline
import platform.MapKit.MKPolylineRenderer
import platform.MapKit.addOverlay
import platform.MapKit.overlays
import platform.MapKit.removeOverlays
import platform.CoreGraphics.CGAffineTransformMakeRotation
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIImage
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIImageSymbolConfiguration
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.darwin.NSObject
import kotlin.math.PI
import kotlin.math.max

/**
 * Built-in Apple MapKit renderer for iOS when `GOOGLE_MAPS_API_KEY` is blank:
 * renders real iOS vector street maps with Sandos Ember kitchen pin, Rider location pin,
 * Emerald/Orange/Teal drop pins, road polyline, dark/light styling, and bounds auto-fit.
 */
@OptIn(ExperimentalForeignApi::class)
internal object AppleMapKitFactory : IosMapViewFactory, IosLiveRouteRenderer {

    private val emberColor = UIColor.colorWithRed(1.0, 0.341, 0.133, 1.0)
    private val emeraldColor = UIColor.colorWithRed(0.133, 0.773, 0.369, 1.0)
    private val tealColor = UIColor.colorWithRed(0.078, 0.722, 0.651, 1.0)
    private val blueRiderColor = UIColor.colorWithRed(0.220, 0.741, 0.973, 1.0)
    private val trailColor = UIColor.colorWithRed(0.55, 0.57, 0.62, 0.55)

    /** Live rider arrow, travelled trail and road ahead of one map view (v2.2.1 live tracking). */
    private class LiveState {
        var rider: SandosMapAnnotation? = null
        var trail: MKPolyline? = null
        var ahead: MKPolyline? = null
        var routeVersion: Int = -1
        var followPaused: Boolean = false
        var lastFollowAtMs: Long = 0L
    }

    private val liveStates = HashMap<Int, LiveState>()

    private class SandosMapAnnotation(
        val pinKind: Kind,
        val stopIndex: Int = 0,
        val bagColor: BagColorTag? = null,
    ) : MKPointAnnotation() {
        enum class Kind { KITCHEN, RIDER, STOP, LIVE_RIDER }

        /** Heading of the live rider arrow in degrees (0 = north). */
        var bearing: Double = 0.0
    }

    private class Delegate : NSObject(), MKMapViewDelegateProtocol {
        var isRoadSnapped: Boolean = true
        var lineColor: UIColor = emberColor
        var trailOverlay: MKPolyline? = null
        var aheadOverlay: MKPolyline? = null

        override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer {
            val polyline = rendererForOverlay as? MKPolyline
                ?: return MKOverlayRenderer(overlay = rendererForOverlay)
            if (polyline === trailOverlay) {
                return MKPolylineRenderer(polyline = polyline).apply {
                    strokeColor = trailColor
                    lineWidth = 3.0
                }
            }
            if (polyline === aheadOverlay) {
                return MKPolylineRenderer(polyline = polyline).apply {
                    strokeColor = emberColor
                    lineWidth = 5.0
                    if (!isRoadSnapped) {
                        lineDashPattern = listOf(8.0, 6.0)
                    }
                }
            }
            return MKPolylineRenderer(polyline = polyline).apply {
                strokeColor = lineColor
                lineWidth = 4.5
                if (!isRoadSnapped) {
                    lineDashPattern = listOf(8.0, 6.0)
                }
            }
        }

        override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
            val ann = viewForAnnotation as? SandosMapAnnotation ?: return null
            if (ann.pinKind == SandosMapAnnotation.Kind.LIVE_RIDER) {
                val liveId = "sandos_live_rider"
                val arrow = mapView.dequeueReusableAnnotationViewWithIdentifier(liveId)
                    ?: MKAnnotationView(annotation = ann, reuseIdentifier = liveId)
                arrow.annotation = ann
                arrow.canShowCallout = false
                arrow.image = riderArrowImage()
                arrow.layer.zPosition = 10.0
                arrow.transform = CGAffineTransformMakeRotation(ann.bearing * PI / 180.0)
                return arrow
            }
            val reuseId = "sandos_pin_${ann.pinKind.name}"
            val view = (mapView.dequeueReusableAnnotationViewWithIdentifier(reuseId) as? MKMarkerAnnotationView)
                ?: MKMarkerAnnotationView(annotation = ann, reuseIdentifier = reuseId)
            view.annotation = ann
            view.canShowCallout = true
            when (ann.pinKind) {
                SandosMapAnnotation.Kind.KITCHEN -> {
                    view.markerTintColor = emberColor
                    view.glyphText = "S"
                }
                SandosMapAnnotation.Kind.RIDER, SandosMapAnnotation.Kind.LIVE_RIDER -> {
                    view.markerTintColor = blueRiderColor
                    view.glyphText = "●"
                }
                SandosMapAnnotation.Kind.STOP -> {
                    view.markerTintColor = when (ann.bagColor) {
                        BagColorTag.TEAL -> tealColor
                        BagColorTag.ORANGE -> emberColor
                        null -> emeraldColor
                    }
                    view.glyphText = if (ann.stopIndex > 0) ann.stopIndex.toString() else "✓"
                }
            }
            return view
        }
    }

    private val delegates = HashMap<Int, Delegate>()
    private val lastCameraKey = HashMap<Int, String>()
    private val lastNonce = HashMap<Int, Int>()

    override fun createView(
        dark: Boolean,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: Double?,
        riderLng: Double?,
        stops: List<TacticalStopMarker>,
        routePoints: List<GeoPoint>,
        isRoadSnapped: Boolean,
        compactCorridor: Boolean,
        interactive: Boolean,
    ): UIView {
        val mapView = MKMapView()
        val key = mapView.hashCode()
        val delegate = Delegate()
        delegates[key] = delegate
        mapView.delegate = delegate
        mapView.showsCompass = false
        mapView.showsScale = false
        updateView(
            view = mapView,
            dark = dark,
            kitchenLat = kitchenLat,
            kitchenLng = kitchenLng,
            riderLat = riderLat,
            riderLng = riderLng,
            stops = stops,
            routePoints = routePoints,
            isRoadSnapped = isRoadSnapped,
            compactCorridor = compactCorridor,
            interactive = interactive,
            recenterNonce = 0,
        )
        return mapView
    }

    override fun updateView(
        view: UIView,
        dark: Boolean,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: Double?,
        riderLng: Double?,
        stops: List<TacticalStopMarker>,
        routePoints: List<GeoPoint>,
        isRoadSnapped: Boolean,
        compactCorridor: Boolean,
        interactive: Boolean,
        recenterNonce: Int,
    ) {
        val mapView = view as? MKMapView ?: return
        val key = mapView.hashCode()
        val delegate = delegates[key] ?: Delegate().also {
            delegates[key] = it
            mapView.delegate = it
        }
        delegate.isRoadSnapped = isRoadSnapped
        delegate.lineColor = when (stops.firstOrNull { it.isFocused && !it.isDelivered }?.bagColor) {
            BagColorTag.TEAL -> tealColor
            BagColorTag.ORANGE -> emberColor
            null -> emberColor
        }

        mapView.overrideUserInterfaceStyle = if (dark) {
            UIUserInterfaceStyle.UIUserInterfaceStyleDark
        } else {
            UIUserInterfaceStyle.UIUserInterfaceStyleLight
        }
        mapView.scrollEnabled = interactive
        mapView.zoomEnabled = interactive
        mapView.rotateEnabled = false
        mapView.pitchEnabled = false

        // Keep the live rider arrow and road split (drawn by updateLive) across structural redraws.
        val live = liveStates[key]
        mapView.removeAnnotations(mapView.annotations.filter { it !== live?.rider })
        mapView.removeOverlays(mapView.overlays.filter { it !== live?.trail && it !== live?.ahead })

        val allPoints = ArrayList<GeoPoint>()
        val safeKitchen = MapGeoMath.sanitizePoint(kitchenLat, kitchenLng)
        allPoints += safeKitchen
        mapView.addAnnotation(
            SandosMapAnnotation(SandosMapAnnotation.Kind.KITCHEN).apply {
                setCoordinate(CLLocationCoordinate2DMake(safeKitchen.lat, safeKitchen.lng))
                setTitle(BrandConfig.BRAND_NAME)
            },
        )

        if (!compactCorridor && riderLat != null && riderLng != null && MapGeoMath.isValidCoordinate(riderLat, riderLng)) {
            val rp = GeoPoint(riderLat, riderLng)
            allPoints += rp
            mapView.addAnnotation(
                SandosMapAnnotation(SandosMapAnnotation.Kind.RIDER).apply {
                    setCoordinate(CLLocationCoordinate2DMake(rp.lat, rp.lng))
                    setTitle("Rider")
                },
            )
        }

        stops.forEachIndexed { idx, s ->
            val sp = MapGeoMath.sanitizePoint(s.lat, s.lng, safeKitchen)
            allPoints += sp
            mapView.addAnnotation(
                SandosMapAnnotation(
                    pinKind = SandosMapAnnotation.Kind.STOP,
                    stopIndex = if (stops.size > 1) idx + 1 else 0,
                    bagColor = s.bagColor,
                ).apply {
                    setCoordinate(CLLocationCoordinate2DMake(sp.lat, sp.lng))
                    setTitle(s.area.ifBlank { s.label })
                },
            )
        }

        val validRoute = routePoints.filter { MapGeoMath.isValidPoint(it) }
        if (validRoute.size >= 2) {
            memScoped {
                val coords: CPointer<CLLocationCoordinate2D> = allocArray<CLLocationCoordinate2D>(validRoute.size)
                validRoute.forEachIndexed { index: Int, pt: GeoPoint ->
                    val slot: CLLocationCoordinate2D = coords[index]
                    slot.latitude = pt.lat
                    slot.longitude = pt.lng
                }
                val polyline = MKPolyline.polylineWithCoordinates(coords, count = validRoute.size.toULong())
                mapView.addOverlay(polyline)
            }
        }

        val cameraKey = allPoints.joinToString(";") { "${it.lat},${it.lng}" }
        val prevNonce = lastNonce[key] ?: -1
        if (prevNonce != recenterNonce) {
            // Recenter resumes the follow-camera after a manual pan / zoom.
            live?.followPaused = false
            live?.lastFollowAtMs = 0L
        }
        if (lastCameraKey[key] != cameraKey || prevNonce != recenterNonce) {
            lastCameraKey[key] = cameraKey
            lastNonce[key] = recenterNonce
            fitRegion(mapView, allPoints, compactCorridor)
        }
    }

    override fun updateLive(
        view: UIView,
        hasRider: Boolean,
        riderLat: Double,
        riderLng: Double,
        bearing: Double,
        consumed: List<GeoPoint>,
        remaining: List<GeoPoint>,
        routeVersion: Int,
        isRoadSnapped: Boolean,
        follow: Boolean,
    ) {
        val mapView = view as? MKMapView ?: return
        val key = mapView.hashCode()
        val live = liveStates.getOrPut(key) { LiveState() }
        val delegate = delegates[key] ?: Delegate().also {
            delegates[key] = it
            mapView.delegate = it
        }

        if (live.routeVersion != routeVersion) {
            live.routeVersion = routeVersion
            val stale = listOfNotNull(live.trail, live.ahead)
            if (stale.isNotEmpty()) mapView.removeOverlays(stale)
            delegate.isRoadSnapped = isRoadSnapped
            live.trail = buildPolyline(consumed)
            live.ahead = buildPolyline(remaining)
            delegate.trailOverlay = live.trail
            delegate.aheadOverlay = live.ahead
            live.trail?.let { mapView.addOverlay(it) }
            live.ahead?.let { mapView.addOverlay(it) }
        }

        if (hasRider && MapGeoMath.isValidCoordinate(riderLat, riderLng)) {
            val ann = live.rider ?: SandosMapAnnotation(SandosMapAnnotation.Kind.LIVE_RIDER).also {
                it.setTitle("Rider")
                live.rider = it
            }
            ann.bearing = bearing
            ann.setCoordinate(CLLocationCoordinate2DMake(riderLat, riderLng))
            if (mapView.annotations.none { it === ann }) mapView.addAnnotation(ann)
            mapView.viewForAnnotation(ann)?.transform = CGAffineTransformMakeRotation(bearing * PI / 180.0)
        } else {
            live.rider?.let { mapView.removeAnnotation(it) }
            live.rider = null
        }

        if (isUserGesturing(mapView)) live.followPaused = true
        if (follow && hasRider && !live.followPaused) {
            val now = PlatformClock.nowMillis()
            if (now - live.lastFollowAtMs >= FOLLOW_INTERVAL_MS) {
                live.lastFollowAtMs = now
                followRegion(mapView, GeoPoint(riderLat, riderLng), remaining)
            }
        }
    }

    private const val FOLLOW_INTERVAL_MS = 1_200L

    private fun buildPolyline(points: List<GeoPoint>): MKPolyline? {
        val valid = points.filter { MapGeoMath.isValidPoint(it) }
        if (valid.size < 2) return null
        return memScoped {
            val coords: CPointer<CLLocationCoordinate2D> = allocArray<CLLocationCoordinate2D>(valid.size)
            valid.forEachIndexed { index: Int, pt: GeoPoint ->
                val slot: CLLocationCoordinate2D = coords[index]
                slot.latitude = pt.lat
                slot.longitude = pt.lng
            }
            MKPolyline.polylineWithCoordinates(coords, count = valid.size.toULong())
        }
    }

    private fun riderArrowImage(): UIImage? {
        val config = UIImageSymbolConfiguration.configurationWithPointSize(30.0)
        val symbol = UIImage.systemImageNamed("location.north.circle.fill", withConfiguration = config)
        return symbol?.imageWithTintColor(emberColor, renderingMode = UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal)
    }

    /** True while the rider's finger is panning / pinching the map (pauses the follow-camera). */
    private fun isUserGesturing(mapView: MKMapView): Boolean {
        val views = ArrayList<UIView>(2)
        views += mapView
        (mapView.subviews.firstOrNull() as? UIView)?.let { views += it }
        return views.any { v ->
            v.gestureRecognizers.orEmpty().any { g ->
                val state = (g as? UIGestureRecognizer)?.state
                state == UIGestureRecognizerStateBegan || state == UIGestureRecognizerStateChanged
            }
        }
    }

    /** Eases the camera to the rider plus the road ahead (close street zoom near the end of the leg). */
    private fun followRegion(mapView: MKMapView, rider: GeoPoint, ahead: List<GeoPoint>) {
        val pts = ArrayList<GeoPoint>(ahead.size + 1)
        pts += rider
        ahead.forEach { if (MapGeoMath.isValidPoint(it)) pts += it }
        val minLat = pts.minOf { it.lat }
        val maxLat = pts.maxOf { it.lat }
        val minLng = pts.minOf { it.lng }
        val maxLng = pts.maxOf { it.lng }
        val region = MKCoordinateRegionMake(
            CLLocationCoordinate2DMake((minLat + maxLat) / 2.0, (minLng + maxLng) / 2.0),
            MKCoordinateSpanMake(max(0.004, (maxLat - minLat) * 1.4), max(0.004, (maxLng - minLng) * 1.4)),
        )
        mapView.setRegion(region, animated = true)
    }

    private fun fitRegion(mapView: MKMapView, pts: List<GeoPoint>, compact: Boolean) {
        if (pts.isEmpty()) {
            val region: CValue<platform.MapKit.MKCoordinateRegion> = MKCoordinateRegionMake(
                CLLocationCoordinate2DMake(MapDefaults.DEFAULT_LAT, MapDefaults.DEFAULT_LNG),
                MKCoordinateSpanMake(0.02, 0.02),
            )
            mapView.setRegion(region, animated = false)
            return
        }
        if (pts.size == 1) {
            val region = MKCoordinateRegionMake(
                CLLocationCoordinate2DMake(pts[0].lat, pts[0].lng),
                MKCoordinateSpanMake(0.015, 0.015),
            )
            mapView.setRegion(region, animated = false)
            return
        }
        var minLat = pts.minOf { it.lat }
        var maxLat = pts.maxOf { it.lat }
        var minLng = pts.minOf { it.lng }
        var maxLng = pts.maxOf { it.lng }
        val latSpan = max(0.008, (maxLat - minLat) * 1.45)
        val lngSpan = max(0.008, (maxLng - minLng) * 1.45)
        val centerLat = (minLat + maxLat) / 2.0
        val centerLng = (minLng + maxLng) / 2.0
        val region = MKCoordinateRegionMake(
            CLLocationCoordinate2DMake(centerLat, centerLng),
            MKCoordinateSpanMake(latSpan, lngSpan),
        )
        mapView.setRegion(region, animated = false)
    }
}
