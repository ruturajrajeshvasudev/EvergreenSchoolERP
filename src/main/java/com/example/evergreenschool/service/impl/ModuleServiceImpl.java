package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.dto.ModuleResponse;
import com.example.evergreenschool.repository.ModuleRepository;
import com.example.evergreenschool.service.ModuleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleServiceImpl implements ModuleService {

    private final ModuleRepository moduleRepository;

    @Override
    @Transactional(readOnly = true)
    public List<ModuleResponse> getAllModules() {

        log.debug("Fetching active modules from database");

        try {

            List<ModuleResponse> modules =
                    moduleRepository.findAllModules()
                            .stream()
                            .map(module -> new ModuleResponse(
                                    module.getId(),
                                    module.getModuleKey(),
                                    module.getModuleName(),
                                    module.getStatus()
                            ))
                            .toList();

            log.debug("Successfully fetched {}  modules",
                    modules.size());

            return modules;

        } catch (DataAccessException exception) {

            log.error("Failed to fetch active modules",
                    exception);

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to fetch modules at the moment. "
                            + "Please try again later."
            );
        }
    }
}