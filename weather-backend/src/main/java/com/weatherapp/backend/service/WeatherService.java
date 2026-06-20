package com.weatherapp.backend.service;

import com.weatherapp.backend.dto.ForecastData;
import com.weatherapp.backend.dto.ForecastEntry;
import com.weatherapp.backend.dto.WeatherData;
import com.weatherapp.backend.model.SearchHistory;
import com.weatherapp.backend.repository.SearchHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class WeatherService {

    private static final Logger logger = LoggerFactory.getLogger(WeatherService.class);

    private static final List<String> POPULAR_CITIES = Arrays.asList(
        "Amsterdam", "Athens", "Auckland", "Agra", "Ahmedabad", "Allahabad", "Amritsar", "Aurangabad",
        "Bangalore", "Bangkok", "Barcelona", "Beijing", "Berlin", "Bhopal", "Bhubaneswar", "Bhiwandi", "Boston", "Brussels", "Buenos Aires",
        "Cairo", "Calgary", "Cape Town", "Chicago", "Copenhagen", "Chennai", "Coimbatore", "Chandigarh",
        "Delhi", "Dubai", "Dublin", "Dhanbad",
        "Faridabad", "Frankfurt",
        "Geneva", "Gurgaon", "Ghaziabad", "Gwalior", "Guntur", "Guwahati",
        "Helsinki", "Hong Kong", "Hyderabad", "Howrah", "Hubli",
        "Istanbul", "Indore",
        "Jaipur", "Jalandhar", "Jabalpur", "Jodhpur", "Johannesburg",
        "Kolkata", "Kanpur", "Kalyan", "Kota",
        "London", "Los Angeles", "Lisbon", "Lucknow", "Ludhiana",
        "Madrid", "Melbourne", "Mexico City", "Miami", "Montreal", "Moscow", "Mumbai", "Munich", "Madurai", "Meerut", "Moradabad", "Mysore",
        "New York", "Noida", "Nagpur", "Nashik", "Navi Mumbai",
        "Oslo",
        "Paris", "Patna", "Pune",
        "Rome", "Rio de Janeiro", "Rajkot", "Ranchi",
        "San Francisco", "Seattle", "Seoul", "Shanghai", "Singapore", "Sydney", "Stockholm", "Surat", "Srinagar", "Solapur", "Saharanpur", "Salem",
        "Tokyo", "Toronto", "Thane", "Tiruchirappalli",
        "Vancouver", "Vienna", "Vadodara", "Varanasi", "Vijayawada", "Vasai-Virar", "Visakhapatnam",
        "Washington", "Warangal",
        "Zurich"
    );

    private final SearchHistoryRepository historyRepository;

    public List<String> getSuggestions(String query) {
        if (query == null || query.trim().length() < 1) {
            return Collections.emptyList();
        }
        String lowerQuery = query.trim().toLowerCase();
        return POPULAR_CITIES.stream()
                .filter(city -> city.toLowerCase().startsWith(lowerQuery))
                .limit(8)
                .toList();
    }
    private final RestTemplate restTemplate;

    @Value("${weather.api.key:}")
    private String apiKey;

    @Value("${weather.api.url:https://api.openweathermap.org/data/2.5}")
    private String apiUrl;

    public WeatherService(SearchHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
        this.restTemplate = new RestTemplate();
    }

    public WeatherData getWeather(String city) {
        WeatherData weatherData;
        
        if (apiKey != null && !apiKey.trim().isEmpty() && !apiKey.equals("YOUR_API_KEY")) {
            try {
                weatherData = fetchFromExternalApi(city);
                logger.info("Fetched current weather for '{}' from external API", city);
            } catch (Exception e) {
                logger.warn("Failed to fetch weather for '{}' from external API ({}). Falling back to Mock service.", city, e.getMessage());
                weatherData = generateMockWeather(city);
            }
        } else {
            logger.info("No API key configured. Generating mock weather for '{}'", city);
            weatherData = generateMockWeather(city);
        }

        // Save successful search to history
        saveToHistory(weatherData);

        return weatherData;
    }

    public ForecastData getForecast(String city) {
        if (apiKey != null && !apiKey.trim().isEmpty() && !apiKey.equals("YOUR_API_KEY")) {
            try {
                return fetchForecastFromExternalApi(city);
            } catch (Exception e) {
                logger.warn("Failed to fetch forecast for '{}' from external API ({}). Falling back to Mock service.", city, e.getMessage());
                return generateMockForecast(city);
            }
        } else {
            return generateMockForecast(city);
        }
    }

    public List<SearchHistory> getSearchHistory() {
        return historyRepository.findTop10ByOrderByTimestampDesc();
    }

    public void deleteHistoryItem(Long id) {
        historyRepository.deleteById(id);
    }

    private void saveToHistory(WeatherData weather) {
        try {
            // Keep history clean by removing older entries of the same city
            List<SearchHistory> existing = historyRepository.findAll();
            existing.stream()
                .filter(h -> h.getCity().equalsIgnoreCase(weather.city()))
                .forEach(h -> historyRepository.delete(h));

            SearchHistory record = new SearchHistory(
                weather.city(),
                weather.temperature(),
                weather.condition(),
                LocalDateTime.now()
            );
            historyRepository.save(record);
        } catch (Exception e) {
            logger.error("Error saving search history: {}", e.getMessage());
        }
    }

    // --- External API Call Helper Methods ---

    @SuppressWarnings("unchecked")
    private WeatherData fetchFromExternalApi(String city) {
        String url = UriComponentsBuilder.fromHttpUrl(apiUrl)
                .path("/weather")
                .queryParam("q", city)
                .queryParam("appid", apiKey)
                .queryParam("units", "metric")
                .toUriString();

        Map<String, Object> response = restTemplate.getForObject(url, Map.class);
        if (response == null) {
            throw new RuntimeException("Empty response from Weather API");
        }

        String cityName = (String) response.get("name");
        Map<String, Object> main = (Map<String, Object>) response.get("main");
        Double temp = ((Number) main.get("temp")).doubleValue();
        Double feelsLike = ((Number) main.get("feels_like")).doubleValue();
        Double tempMin = ((Number) main.get("temp_min")).doubleValue();
        Double tempMax = ((Number) main.get("temp_max")).doubleValue();
        Integer humidity = ((Number) main.get("humidity")).intValue();
        Integer pressure = ((Number) main.get("pressure")).intValue();

        List<Map<String, Object>> weatherList = (List<Map<String, Object>>) response.get("weather");
        Map<String, Object> weather = weatherList.get(0);
        String condition = (String) weather.get("main");
        String description = (String) weather.get("description");
        String icon = (String) weather.get("icon");

        Map<String, Object> wind = (Map<String, Object>) response.get("wind");
        Double windSpeed = ((Number) wind.get("speed")).doubleValue();
        Integer windDirection = wind.containsKey("deg") ? ((Number) wind.get("deg")).intValue() : 0;

        Map<String, Object> sys = (Map<String, Object>) response.get("sys");
        long sunriseTime = ((Number) sys.get("sunrise")).longValue();
        long sunsetTime = ((Number) sys.get("sunset")).longValue();

        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("hh:mm a");
        String sunriseStr = LocalDateTime.ofInstant(Instant.ofEpochSecond(sunriseTime), ZoneId.systemDefault()).format(timeFormatter);
        String sunsetStr = LocalDateTime.ofInstant(Instant.ofEpochSecond(sunsetTime), ZoneId.systemDefault()).format(timeFormatter);

        // UV Index requires a separate call in OpenWeatherMap 2.5, so we can mock or estimate it
        Double uvIndex = Math.round((3.0 + Math.random() * 6.0) * 10.0) / 10.0;

        return new WeatherData(
                cityName, temp, feelsLike, tempMin, tempMax, condition,
                description, icon, humidity, windSpeed, windDirection,
                pressure, uvIndex, sunriseStr, sunsetStr
        );
    }

    @SuppressWarnings("unchecked")
    private ForecastData fetchForecastFromExternalApi(String city) {
        String url = UriComponentsBuilder.fromHttpUrl(apiUrl)
                .path("/forecast")
                .queryParam("q", city)
                .queryParam("appid", apiKey)
                .queryParam("units", "metric")
                .toUriString();

        Map<String, Object> response = restTemplate.getForObject(url, Map.class);
        if (response == null) {
            throw new RuntimeException("Empty response from Forecast API");
        }

        Map<String, Object> cityMap = (Map<String, Object>) response.get("city");
        String cityName = (String) cityMap.get("name");

        List<Map<String, Object>> list = (List<Map<String, Object>>) response.get("list");
        List<ForecastEntry> forecasts = new ArrayList<>();
        
        // OpenWeatherMap returns 3-hour forecasts. We pick 1 forecast per day (around midday).
        // Let's filter to select the entry closest to 12:00 PM for each day.
        Map<String, Map<String, Object>> dailyEntries = new LinkedHashMap<>();
        for (Map<String, Object> entry : list) {
            String dtTxt = (String) entry.get("dt_txt"); // e.g. "2026-06-20 12:00:00"
            String dateStr = dtTxt.substring(0, 10);
            String timeStr = dtTxt.substring(11, 19);

            // Prefer midday data (12:00:00), or if not available, the first one seen
            if (!dailyEntries.containsKey(dateStr) || timeStr.equals("12:00:00")) {
                dailyEntries.put(dateStr, entry);
            }
        }

        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("EEEE");
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("MMM dd");

        int daysLimit = 0;
        for (Map.Entry<String, Map<String, Object>> entry : dailyEntries.entrySet()) {
            if (daysLimit >= 5) break;

            LocalDate date = LocalDate.parse(entry.getKey());
            Map<String, Object> value = entry.getValue();

            Map<String, Object> main = (Map<String, Object>) value.get("main");
            Double tempMin = ((Number) main.get("temp_min")).doubleValue();
            Double tempMax = ((Number) main.get("temp_max")).doubleValue();
            Integer humidity = ((Number) main.get("humidity")).intValue();

            List<Map<String, Object>> weatherList = (List<Map<String, Object>>) value.get("weather");
            Map<String, Object> weather = weatherList.get(0);
            String condition = (String) weather.get("main");
            String description = (String) weather.get("description");
            String icon = (String) weather.get("icon");

            forecasts.add(new ForecastEntry(
                    date.format(dayFormatter),
                    date.format(dateFormatter),
                    tempMin,
                    tempMax,
                    condition,
                    description,
                    icon,
                    humidity
            ));
            daysLimit++;
        }

        return new ForecastData(cityName, forecasts);
    }

    // --- Deterministic Mock Weather Generation Service ---

    private WeatherData generateMockWeather(String city) {
        String cleanCity = formatCityName(city);
        int hash = Math.abs(cleanCity.hashCode());
        
        // Define Climate Zone parameters based on Hash
        int zone = hash % 4;
        
        Double temperature;
        Double feelsLike;
        Double tempMin;
        Double tempMax;
        String condition;
        String description;
        String icon;
        Integer humidity;
        Double windSpeed;
        Integer windDirection = hash % 360;
        Integer pressure = 1000 + (hash % 30);
        Double uvIndex;
        String sunrise;
        String sunset;

        // Custom parameters for globally recognized cities
        if (cleanCity.equalsIgnoreCase("London")) {
            temperature = 14.5; condition = "Rain"; description = "light drizzle"; icon = "09d"; humidity = 82; windSpeed = 5.2; uvIndex = 3.2;
        } else if (cleanCity.equalsIgnoreCase("Paris")) {
            temperature = 18.0; condition = "Clouds"; description = "scattered clouds"; icon = "03d"; humidity = 65; windSpeed = 3.4; uvIndex = 4.8;
        } else if (cleanCity.equalsIgnoreCase("New York")) {
            temperature = 22.5; condition = "Clear"; description = "clear sky"; icon = "01d"; humidity = 45; windSpeed = 4.1; uvIndex = 6.5;
        } else if (cleanCity.equalsIgnoreCase("Tokyo")) {
            temperature = 20.0; condition = "Clouds"; description = "overcast clouds"; icon = "04d"; humidity = 70; windSpeed = 2.8; uvIndex = 5.0;
        } else if (cleanCity.equalsIgnoreCase("Dubai")) {
            temperature = 38.0; condition = "Clear"; description = "sunny and hot"; icon = "01d"; humidity = 20; windSpeed = 3.1; uvIndex = 10.0;
        } else if (cleanCity.equalsIgnoreCase("Sydney")) {
            temperature = 16.5; condition = "Clear"; description = "clear sky"; icon = "01d"; humidity = 55; windSpeed = 6.0; uvIndex = 5.5;
        } else if (cleanCity.equalsIgnoreCase("Mumbai")) {
            temperature = 30.0; condition = "Thunderstorm"; description = "thunderstorm with heavy rain"; icon = "11d"; humidity = 88; windSpeed = 8.5; uvIndex = 7.5;
        } else {
            // General climate zone calculation
            switch (zone) {
                case 0: // Desert (Hot & Dry)
                    temperature = 30.0 + (hash % 10);
                    condition = "Clear";
                    description = "clear sky";
                    icon = "01d";
                    humidity = 10 + (hash % 15);
                    windSpeed = 2.5 + (hash % 4);
                    uvIndex = 8.0 + (hash % 3);
                    break;
                case 1: // Tropical (Hot & Wet)
                    temperature = 25.0 + (hash % 6);
                    condition = "Rain";
                    description = "moderate rain";
                    icon = "10d";
                    humidity = 75 + (hash % 20);
                    windSpeed = 4.0 + (hash % 5);
                    uvIndex = 6.0 + (hash % 4);
                    break;
                case 2: // Temperate (Mild & Cloudy)
                    temperature = 12.0 + (hash % 12);
                    condition = "Clouds";
                    description = "broken clouds";
                    icon = "04d";
                    humidity = 50 + (hash % 30);
                    windSpeed = 1.5 + (hash % 5);
                    uvIndex = 3.0 + (hash % 4);
                    break;
                default: // Polar / Cold
                    temperature = -10.0 + (hash % 15);
                    condition = "Snow";
                    description = "snow flurries";
                    icon = "13d";
                    humidity = 60 + (hash % 25);
                    windSpeed = 5.0 + (hash % 8);
                    uvIndex = 0.5 + (hash % 2);
                    break;
            }
        }

        feelsLike = temperature + (humidity > 70 ? 1.5 : -1.0);
        tempMin = temperature - 2.5;
        tempMax = temperature + 3.0;
        
        // Sunrise/Sunset calculations
        int sunriseHour = 5 + (hash % 2);
        int sunriseMin = hash % 60;
        int sunsetHour = 18 + (hash % 2);
        int sunsetMin = (hash + 15) % 60;

        sunrise = String.format("%02d:%02d AM", sunriseHour, sunriseMin);
        sunset = String.format("%02d:%02d PM", sunsetHour - 12, sunsetMin);

        return new WeatherData(
                cleanCity,
                Math.round(temperature * 10.0) / 10.0,
                Math.round(feelsLike * 10.0) / 10.0,
                Math.round(tempMin * 10.0) / 10.0,
                Math.round(tempMax * 10.0) / 10.0,
                condition,
                description,
                icon,
                humidity,
                Math.round(windSpeed * 10.0) / 10.0,
                windDirection,
                pressure,
                uvIndex,
                sunrise,
                sunset
        );
    }

    private ForecastData generateMockForecast(String city) {
        String cleanCity = formatCityName(city);
        WeatherData current = generateMockWeather(cleanCity);
        int hash = Math.abs(cleanCity.hashCode());

        List<ForecastEntry> forecasts = new ArrayList<>();
        LocalDate today = LocalDate.now();

        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("EEEE");
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("MMM dd");

        // List of possible conditions to cycle through to make it look dynamic
        String[] conditions = {"Clear", "Clouds", "Rain", "Snow", "Thunderstorm"};
        String[] descriptions = {"clear sky", "broken clouds", "moderate rain", "light snow", "isolated thunderstorms"};
        String[] icons = {"01d", "04d", "10d", "13d", "11d"};

        for (int i = 1; i <= 5; i++) {
            LocalDate forecastDate = today.plusDays(i);
            
            // Generate minor deviations based on hash and forecast day offset
            int shift = (hash + i) % 5;
            double tempDeviation = (double) ((hash * i) % 7) - 3.5;
            
            double dailyMin = current.tempMin() + tempDeviation;
            double dailyMax = current.tempMax() + tempDeviation;
            
            // Keep temperatures bound logically
            if (dailyMin > dailyMax) {
                double temp = dailyMin;
                dailyMin = dailyMax;
                dailyMax = temp;
            }

            // Decide condition based on base condition + shift
            String condition;
            String description;
            String icon;

            // If it's a extreme climate (e.g. desert or polar), keep it consistent
            if (current.condition().equals("Clear") && current.temperature() > 30.0) {
                // Dubai stays clear/sunny
                condition = "Clear";
                description = "sunny";
                icon = "01d";
            } else if (current.condition().equals("Snow")) {
                // Polar stays snowy/cloudy
                condition = (shift % 2 == 0) ? "Snow" : "Clouds";
                description = (shift % 2 == 0) ? "snow showers" : "cloudy";
                icon = (shift % 2 == 0) ? "13d" : "03d";
            } else {
                condition = conditions[shift];
                description = descriptions[shift];
                icon = icons[shift];
            }

            int humidity = Math.max(10, Math.min(95, current.humidity() + (shift * 5) - 10));

            forecasts.add(new ForecastEntry(
                    forecastDate.format(dayFormatter),
                    forecastDate.format(dateFormatter),
                    Math.round(dailyMin * 10.0) / 10.0,
                    Math.round(dailyMax * 10.0) / 10.0,
                    condition,
                    description,
                    icon,
                    humidity
            ));
        }

        return new ForecastData(cleanCity, forecasts);
    }

    private String formatCityName(String city) {
        if (city == null || city.trim().isEmpty()) {
            return "Unknown";
        }
        String[] words = city.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.length() > 0) {
                sb.append(Character.toUpperCase(word.charAt(0)))
                  .append(word.substring(1).toLowerCase())
                  .append(" ");
            }
        }
        return sb.toString().trim();
    }
}
