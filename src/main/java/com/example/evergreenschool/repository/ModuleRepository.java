package com.example.evergreenschool.repository;

import com.example.evergreenschool.entity.Module;
import com.example.evergreenschool.repository.projection.ModuleProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface ModuleRepository
        extends Repository<Module, Long> {

    @Query(value = """
            SELECT
                id,
                module_key AS moduleKey,
                module_name AS moduleName,
                status,
                description,
                always_included AS alwaysIncluded
            FROM modules
            ORDER BY id
            """, nativeQuery = true)
    List<ModuleProjection> findAllModules();
}