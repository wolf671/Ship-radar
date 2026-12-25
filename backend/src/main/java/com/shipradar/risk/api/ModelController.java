package com.shipradar.risk.api;

import com.shipradar.risk.application.ModelRegistry;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The path is protected by AdminTokenConfiguration. */
@RestController
@RequestMapping("/api/v1/admin/models")
class ModelController {

    private final ModelRegistry registry;

    ModelController(ModelRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void register(@Valid @RequestBody ModelRegistration model) {
        if (!registry.add(model.toModel())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This version is recorded already");
        }
    }
}
