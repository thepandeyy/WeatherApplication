package com.weatherapp.backend.dto;

public record ForecastEntry(
    String dayName,
    String date,
    Double tempMin,
    Double tempMax,
    String condition,
    String description,
    String icon,
    Integer humidity
) {}
