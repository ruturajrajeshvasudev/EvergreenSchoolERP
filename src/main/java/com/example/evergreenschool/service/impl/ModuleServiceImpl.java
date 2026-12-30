package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.ModuleResponse;
import com.example.evergreenschool.repository.ModuleRepository;
import com.example.evergreenschool.service.ModuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ModuleServiceImpl implements ModuleService {

    private final ModuleRepository moduleRepository;

    @Override
    public List<ModuleResponse> getAllModules() {

        return moduleRepository.findAllModules()
                .stream()
                .map(module -> new ModuleResponse(
                        module.getId(),
                        module.getModuleKey(),
                        module.getModuleName(),
                        module.getStatus(),
                        module.getDescription(),
                        module.getAlwaysIncluded()
                ))
                .toList();
    }
}
