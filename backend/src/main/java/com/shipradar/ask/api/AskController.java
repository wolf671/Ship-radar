package com.shipradar.ask.api;

import com.shipradar.ask.application.AskService;
import com.shipradar.ask.application.AskService.NoAnswerException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/ask")
class AskController {

    private final AskService service;

    AskController(AskService service) {
        this.service = service;
    }

    @PostMapping
    AskAnswer ask(@Valid @RequestBody AskRequest request) {
        try {
            return service.ask(request.question());
        } catch (NoAnswerException e) {
            throw new ResponseStatusException(
                    e.temporary() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }
    }
}
