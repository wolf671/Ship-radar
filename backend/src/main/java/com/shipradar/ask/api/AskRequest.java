package com.shipradar.ask.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record AskRequest(@NotBlank @Size(max = 500) String question) {
}
