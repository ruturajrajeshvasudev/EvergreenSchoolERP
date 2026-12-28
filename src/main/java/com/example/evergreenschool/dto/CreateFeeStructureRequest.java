package com.example.evergreenschool.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateFeeStructureRequest(

        // One structure is made for each class
        @NotEmpty(message = "Please select at least one class.")
        @Size(max = 100, message = "At most 100 classes can be selected.")
        List<@NotNull(message = "Invalid class ID.") @Positive(message = "Invalid class ID.") Long> classIds,

        @NotBlank(message = "Please enter a name for the fee structure.")
        @Size(max = 100, message = "Fee structure name cannot exceed 100 characters.")
        String structureName,

        @NotEmpty(message = "Please add at least one fee.")
        @Size(max = 50, message = "A fee structure can have at most 50 fees.")
        List<@NotNull(message = "Fee details are required.") @Valid FeeAmountRequest> fees

) {
}
