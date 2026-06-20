package com.weatherapp.backend.dto;

import java.util.List;

public record ForecastData(
    String city,
    List<ForecastEntry> forecasts
) {}
