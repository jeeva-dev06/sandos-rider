#if canImport(GoogleMaps)
import CoreLocation
import GoogleMaps
import SandosRiderShared
import UIKit

/// Native `GMSMapView` renderer used on iOS whenever `GOOGLE_MAPS_API_KEY` is provided in `Config.xcconfig`.
final class IosGoogleMapFactory: NSObject, IosMapViewFactory {

    private let emberColor = UIColor(red: 1.0, green: 0.341, blue: 0.133, alpha: 1.0)
    private let emeraldColor = UIColor(red: 0.133, green: 0.773, blue: 0.369, alpha: 1.0)
    private let tealColor = UIColor(red: 0.078, green: 0.722, blue: 0.651, alpha: 1.0)
    private let riderBlue = UIColor(red: 0.220, green: 0.741, blue: 0.973, alpha: 1.0)

    private var lastCameraKeyByView: [ObjectIdentifier: String] = [:]
    private var lastNonceByView: [ObjectIdentifier: Int32] = [:]
    private var lastDarkByView: [ObjectIdentifier: Bool] = [:]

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
}
#endif
