package dev.yggdrasil.core.evaluator;

/**
 * Target geolocation point paired with a radius threshold in kilometers.
 */
record GeolocationTarget(GeolocationPoint point, double radiusKilometers) {
}
