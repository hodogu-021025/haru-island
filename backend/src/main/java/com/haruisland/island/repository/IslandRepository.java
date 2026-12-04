package com.haruisland.island.repository;

import com.haruisland.island.domain.Island;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IslandRepository extends JpaRepository<Island, Long> {}
