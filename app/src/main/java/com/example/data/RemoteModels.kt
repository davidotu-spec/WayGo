package com.example.data

internal fun Map<String, Any?>.number(key: String): Double = (get(key) as? Number)?.toDouble() ?: 0.0
internal fun Map<String, Any?>.string(key: String): String = get(key) as? String ?: ""
internal fun Map<String, Any?>.ride(): ActiveRideRequest = ActiveRideRequest(
    requestId = string("requestId"), passengerId = string("passengerId"), passengerName = string("passengerName"), passengerPhone = string("passengerPhone"),
    pickupName = string("pickupName"), pickupLat = number("pickupLat"), pickupLng = number("pickupLng"),
    dropoffName = string("dropoffName"), dropoffLat = number("dropoffLat"), dropoffLng = number("dropoffLng"), vehicleType = string("vehicleType"),
    fareGmd = number("fareGmd").toInt(), paymentMethod = string("paymentMethod"), status = string("status"), driverId = get("driverId") as? String,
    driverName = get("driverName") as? String, driverPhone = get("driverPhone") as? String, vehiclePlate = get("vehiclePlate") as? String,
    verificationPin = string("verificationPin"), preferences = string("preferences"), distanceKm = number("distanceKm"),
    createdAt = number("createdAt").toLong(), updatedAt = number("updatedAt").toLong()
)
internal fun Map<String, Any?>.location(): DriverLocationData = DriverLocationData(
    driverId = string("driverId"), driverName = string("driverName"), driverPhone = string("driverPhone"), vehicleType = string("vehicleType"),
    vehiclePlate = string("vehiclePlate"), latitude = number("latitude"), longitude = number("longitude"), bearing = number("bearing").toFloat(),
    speedMps = number("speedMps").toFloat(), isOnline = get("isOnline") == true, isAvailable = get("isAvailable") == true,
    lastUpdated = number("lastUpdated").toLong(), distanceFromPickupKm = number("distanceFromPickupKm")
)
internal fun ActiveRideRequest.trip(): TripEntity = TripEntity(
    id = requestId, passengerName = passengerName, driverId = driverId, driverName = driverName, vehicleType = vehicleType, vehiclePlate = vehiclePlate,
    pickupName = pickupName, dropoffName = dropoffName, pickupLat = pickupLat, pickupLng = pickupLng, dropoffLat = dropoffLat, dropoffLng = dropoffLng,
    fareGmd = fareGmd, paymentMethod = paymentMethod, status = status, verificationPin = verificationPin, preferences = preferences, timestamp = createdAt
)
@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>.maps(key: String): List<Map<String, Any?>> = get(key) as? List<Map<String, Any?>> ?: emptyList()

internal fun Map<String,Any?>.driver():DriverEntity=DriverEntity(
    id=string("id"),name=string("name"),phone=string("phone"),vehicleType=string("vehicleType"),vehiclePlate=string("vehiclePlate"),
    rating=number("rating").toFloat(),approvalStatus=string("approvalStatus"),isOnline=false,currentLat=0.0,currentLng=0.0,
    driverLicense=string("driverLicense"),isVerified=get("approvalStatus")=="APPROVED"
)
