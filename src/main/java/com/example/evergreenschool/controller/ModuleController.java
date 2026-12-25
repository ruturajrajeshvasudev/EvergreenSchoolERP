package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.ModuleResponse;
import com.example.evergreenschool.service.ModuleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/modules")
public class ModuleController {

    private final ModuleService moduleService;

    @GetMapping
    public ResponseEntity<List<ModuleResponse>> getAllModules() {

        log.debug("Received request to fetch available modules");

        return ResponseEntity.ok(
                moduleService.getAllModules()
        );
    }
}