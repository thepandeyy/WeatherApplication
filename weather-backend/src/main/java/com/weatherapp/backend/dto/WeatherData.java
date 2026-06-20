package com.weatherapp.backend.dto;

public record WeatherData(
    String city,
    Double temperature,
    Double feelsLike,
    Double tempMin,
    Double tempMax,
    String condition,
    String description,
    String icon,
    Integer humidity,
    Double windSpeed,
    Integer windDirection,
    Integer pressure,
    Double uvIndex,
    String sunrise,
    String sunset
) {}
