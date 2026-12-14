#if canImport(GoogleMaps)
import CoreLocation
import GoogleMaps
import SandosRiderShared
import UIKit

/// Live rider arrow, travelled trail and road ahead of one `GMSMapView` (v2.2.1 live tracking).
private final class LiveRouteLayer {
    var rider: GMSMarker?
    var trail: GMSPolyline?
    var ahead: GMSPolyline?
    var routeVersion: Int32 = -1
    var followPaused = false
    var lastFollow: CFTimeInterval = 0
}

/// Native `GMSMapView` renderer used on iOS whenever `GOOGLE_MAPS_API_KEY` is provided in `Config.xcconfig`.
final class IosGoogleMapFactory: NSObject, IosMapViewFactory, IosLiveRouteRenderer, GMSMapViewDelegate {

    private let emberColor = UIColor(red: 1.0, green: 0.341, blue: 0.133, alpha: 1.0)
    private let emeraldColor = UIColor(red: 0.133, green: 0.773, blue: 0.369, alpha: 1.0)
    private let tealColor = UIColor(red: 0.078, green: 0.722, blue: 0.651, alpha: 1.0)
    private let riderBlue = UIColor(red: 0.220, green: 0.741, blue: 0.973, alpha: 1.0)

    private var lastCameraKeyByView: [ObjectIdentifier: String] = [:]
    private var lastNonceByView: [ObjectIdentifier: Int32] = [:]
    private var lastDarkByView: [ObjectIdentifier: Bool] = [:]
    private var liveByView: [ObjectIdentifier: LiveRouteLayer] = [:]
    private let trailColor = UIColor(red: 0.55, green: 0.57, blue: 0.62, alpha: 0.55)

    func createView(
        dark: Bool,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: KotlinDouble?,
        riderLng: KotlinDouble?,
        stops: [TacticalStopMarker],
        routePoints: [GeoPoint],
        isRoadSnapped: Bool,
        compactCorridor: Bool,
        interactive: Bool
    ) -> UIView {
        let camera = GMSCameraPosition.camera(withLatitude: kitchenLat, longitude: kitchenLng, zoom: 14.5)
        let options = GMSMapViewOptions()
        options.camera = camera
        let mapView = GMSMapView(options: options)
        mapView.isMyLocationEnabled = false
        mapView.settings.compassButton = false
        mapView.settings.myLocationButton = false
        mapView.settings.rotateGestures = false
        mapView.settings.tiltGestures = false
        mapView.delegate = self
        updateView(
            view: mapView,
            dark: dark,
            kitchenLat: kitchenLat,
            kitchenLng: kitchenLng,
            riderLat: riderLat,
            riderLng: riderLng,
            stops: stops,
            routePoints: routePoints,
            isRoadSnapped: isRoadSnapped,
            compactCorridor: compactCorridor,
            interactive: interactive,
            recenterNonce: 0
        )
        return mapView
    }

    func updateView(
        view: UIView,
        dark: Bool,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: KotlinDouble?,
        riderLng: KotlinDouble?,
        stops: [TacticalStopMarker],
        routePoints: [GeoPoint],
        isRoadSnapped: Bool,
        compactCorridor: Bool,
        interactive: Bool,
        recenterNonce: Int32
    ) {
        guard let mapView = view as? GMSMapView else { return }
        let key = ObjectIdentifier(mapView)

        if lastDarkByView[key] != dark {
            lastDarkByView[key] = dark
            let styleJson = SandosMapStyles.shared.forTheme(dark: dark)
            mapView.mapStyle = try? GMSMapStyle(jsonString: styleJson)
        }

        mapView.settings.setAllGesturesEnabled(interactive)
        mapView.clear()
        // `clear()` also removes the live layer: put the rider arrow and road split back.
        if let live = liveByView[key] {
            live.trail?.map = mapView
            live.ahead?.map = mapView
            live.rider?.map = mapView
            if lastNonceByView[key] != recenterNonce {
                live.followPaused = false
                live.lastFollow = 0
            }
        }

        var boundPoints: [CLLocationCoordinate2D] = []
        let kitchenCoord = CLLocationCoordinate2D(latitude: kitchenLat, longitude: kitchenLng)
        boundPoints.append(kitchenCoord)

        let kitchenPin = GMSMarker(position: kitchenCoord)
        kitchenPin.title = "Sandos"
        kitchenPin.icon = GMSMarker.markerImage(with: emberColor)
        kitchenPin.groundAnchor = CGPoint(x: 0.5, y: 1.0)
        kitchenPin.map = mapView

        if !compactCorridor, let rLat = riderLat?.doubleValue, let rLng = riderLng?.doubleValue {
            let riderCoord = CLLocationCoordinate2D(latitude: rLat, longitude: rLng)
            boundPoints.append(riderCoord)
            let riderPin = GMSMarker(position: riderCoord)
            riderPin.title = "Rider"
            riderPin.icon = GMSMarker.markerImage(with: riderBlue)
            riderPin.map = mapView
        }

        var lineColor = emberColor
        for (idx, stop) in stops.enumerated() {
            let coord = CLLocationCoordinate2D(latitude: stop.lat, longitude: stop.lng)
            boundPoints.append(coord)
            let bagName = stop.bagColor?.name
            let color: UIColor = (bagName == "TEAL") ? tealColor : ((bagName == "ORANGE") ? emberColor : emeraldColor)
            if stop.isFocused && !stop.isDelivered {
                lineColor = color
            }
            let pin = GMSMarker(position: coord)
            pin.title = stop.area.isEmpty ? stop.label : stop.area
            pin.snippet = stops.count > 1 ? "Stop \(idx + 1)" : nil
            pin.icon = GMSMarker.markerImage(with: color)
            pin.map = mapView
        }

        if routePoints.count >= 2 {
            let path = GMSMutablePath()
            for pt in routePoints {
                path.add(CLLocationCoordinate2D(latitude: pt.lat, longitude: pt.lng))
            }
            let polyline = GMSPolyline(path: path)
            polyline.strokeWidth = 4.5
            polyline.strokeColor = lineColor
            polyline.geodesic = !isRoadSnapped
            polyline.map = mapView
        }

        let cameraKey = boundPoints.map { "\($0.latitude),\($0.longitude)" }.joined(separator: ";")
        if lastCameraKeyByView[key] != cameraKey || lastNonceByView[key] != recenterNonce {
            lastCameraKeyByView[key] = cameraKey
            lastNonceByView[key] = recenterNonce
            if boundPoints.count >= 2 {
                var bounds = GMSCoordinateBounds(coordinate: boundPoints[0], coordinate: boundPoints[0])
                for pt in boundPoints.dropFirst() {
                    bounds = bounds.includingCoordinate(pt)
                }
                let update = GMSCameraUpdate.fit(bounds, withPadding: compactCorridor ? 28.0 : 56.0)
                mapView.moveCamera(update)
            } else if let first = boundPoints.first {
                let update = GMSCameraUpdate.setTarget(first, zoom: compactCorridor ? 14.2 : 14.8)
                mapView.moveCamera(update)
            }
        }
    }

    // MARK: - Live tracking (IosLiveRouteRenderer)

    func updateLive(
        view: UIView,
        hasRider: Bool,
        riderLat: Double,
        riderLng: Double,
        bearing: Double,
        consumed: [GeoPoint],
        remaining: [GeoPoint],
        routeVersion: Int32,
        isRoadSnapped: Bool,
        follow: Bool
    ) {
        guard let mapView = view as? GMSMapView else { return }
        let live = layer(for: mapView)

        if live.routeVersion != routeVersion {
            live.routeVersion = routeVersion
            live.trail?.map = nil
            live.ahead?.map = nil
            live.trail = makePolyline(consumed, color: trailColor, width: 3.0, zIndex: 1)
            live.ahead = makePolyline(remaining, color: emberColor, width: 5.0, zIndex: 2)
            live.ahead?.geodesic = !isRoadSnapped
            live.trail?.map = mapView
            live.ahead?.map = mapView
        }

        if hasRider {
            let coord = CLLocationCoordinate2D(latitude: riderLat, longitude: riderLng)
            let marker = live.rider ?? makeRiderMarker()
            marker.position = coord
            marker.rotation = bearing
            if marker.map !== mapView {
                marker.map = mapView
            }
            live.rider = marker

            if follow && !live.followPaused {
                let now = CACurrentMediaTime()
                if now - live.lastFollow >= 1.2 {
                    live.lastFollow = now
                    mapView.animate(with: followUpdate(rider: coord, ahead: remaining))
                }
            }
        } else {
            live.rider?.map = nil
            live.rider = nil
        }
    }

    /// A pan / pinch by the rider pauses the follow-camera until Recenter.
    func mapView(_ mapView: GMSMapView, willMove gesture: Bool) {
        if gesture {
            layer(for: mapView).followPaused = true
        }
    }

    private func layer(for mapView: GMSMapView) -> LiveRouteLayer {
        let key = ObjectIdentifier(mapView)
        if let existing = liveByView[key] {
            return existing
        }
        let created = LiveRouteLayer()
        liveByView[key] = created
        return created
    }

    private func makePolyline(_ points: [GeoPoint], color: UIColor, width: CGFloat, zIndex: Int32) -> GMSPolyline? {
        guard points.count >= 2 else { return nil }
        let path = GMSMutablePath()
        for pt in points {
            path.add(CLLocationCoordinate2D(latitude: pt.lat, longitude: pt.lng))
        }
        let line = GMSPolyline(path: path)
        line.strokeWidth = width
        line.strokeColor = color
        line.zIndex = zIndex
        return line
    }

    private func makeRiderMarker() -> GMSMarker {
        let marker = GMSMarker()
        let config = UIImage.SymbolConfiguration(pointSize: 30, weight: .bold)
        marker.icon = UIImage(systemName: "location.north.circle.fill", withConfiguration: config)?
            .withTintColor(emberColor, renderingMode: .alwaysOriginal)
        marker.groundAnchor = CGPoint(x: 0.5, y: 0.5)
        marker.isFlat = true
        marker.zIndex = 5
        marker.title = "Rider"
        return marker
    }

    /// The rider plus the road ahead, or a close street zoom for the last few hundred metres.
    private func followUpdate(rider: CLLocationCoordinate2D, ahead: [GeoPoint]) -> GMSCameraUpdate {
        var bounds = GMSCoordinateBounds(coordinate: rider, coordinate: rider)
        for pt in ahead {
            bounds = bounds.includingCoordinate(CLLocationCoordinate2D(latitude: pt.lat, longitude: pt.lng))
        }
        let ne = CLLocation(latitude: bounds.northEast.latitude, longitude: bounds.northEast.longitude)
        let sw = CLLocation(latitude: bounds.southWest.latitude, longitude: bounds.southWest.longitude)
        if ne.distance(from: sw) < 260 {
            return GMSCameraUpdate.setTarget(rider, zoom: 17)
        }
        return GMSCameraUpdate.fit(bounds, withPadding: 56.0)
    }
}
#endif
