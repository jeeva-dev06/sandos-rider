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
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.darwin.NSObject
import kotlin.math.max

/**
 * Built-in Apple MapKit renderer for iOS when `GOOGLE_MAPS_API_KEY` is blank:
 * renders real iOS vector street maps with Sandos Ember kitchen pin, Rider location pin,
 * Emerald/Orange/Teal drop pins, road polyline, dark/light styling, and bounds auto-fit.
 */
@OptIn(ExperimentalForeignApi::class)
internal object AppleMapKitFactory : IosMapViewFactory {

    private val emberColor = UIColor.colorWithRed(1.0, 0.341, 0.133, 1.0)
    private val emeraldColor = UIColor.colorWithRed(0.133, 0.773, 0.369, 1.0)
    private val tealColor = UIColor.colorWithRed(0.078, 0.722, 0.651, 1.0)
    private val blueRiderColor = UIColor.colorWithRed(0.220, 0.741, 0.973, 1.0)

    private class SandosMapAnnotation(
        val pinKind: Kind,
        val stopIndex: Int = 0,
        val bagColor: BagColorTag? = null,
    ) : MKPointAnnotation() {
        enum class Kind { KITCHEN, RIDER, STOP }
    }

    private class Delegate : NSObject(), MKMapViewDelegateProtocol {
        var isRoadSnapped: Boolean = true
        var lineColor: UIColor = emberColor

        override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer {
            val polyline = rendererForOverlay as? MKPolyline
                ?: return MKOverlayRenderer(overlay = rendererForOverlay)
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
                SandosMapAnnotation.Kind.RIDER -> {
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

        mapView.removeAnnotations(mapView.annotations)
        mapView.removeOverlays(mapView.overlays)

        val allPoints = ArrayList<GeoPoint>()
        val safeKitchen = MapGeoMath.sanitizePoint(kitchenLat, kitchenLng)
        allPoints += safeKitchen
        mapView.addAnnotation(
            SandosMapAnnotation(SandosMapAnnotation.Kind.KITCHEN).apply {
                setCoordinate(CLLocationCoordinate2DMake(safeKitchen.lat, safeKitchen.lng))
                setTitle("Sandos")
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
        if (lastCameraKey[key] != cameraKey || prevNonce != recenterNonce) {
            lastCameraKey[key] = cameraKey
            lastNonce[key] = recenterNonce
            fitRegion(mapView, allPoints, compactCorridor)
        }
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
