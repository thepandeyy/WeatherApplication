package com.weatherapp.backend.repository;

import com.weatherapp.backend.model.SearchHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface SearchHistoryRepository extends JpaRepository<SearchHistory, Long> {
    List<SearchHistory> findAllByOrderByTimestampDesc();
    
    // Optional: limit queries to prevent history from getting too large
    List<SearchHistory> findTop10ByOrderByTimestampDesc();
}
