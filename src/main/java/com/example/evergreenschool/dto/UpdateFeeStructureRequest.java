package com.example.evergreenschool.dto;

import com.example.evergreenschool.domain.FeeRecordStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateFeeStructureRequest(

        @NotBlank(message = "Please enter a name for the fee structure.")
        @Size(max = 100, message = "Fee structure name cannot exceed 100 characters.")
        String structureName,

        @NotNull(message = "Please select a status.")
        FeeRecordStatus status,

        // The full list: a fee that is left out is taken out of the structure
        @NotEmpty(message = "Please add at least one fee.")
        @Size(max = 50, message = "A fee structure can have at most 50 fees.")
        List<@NotNull(message = "Fee details are required.") @Valid FeeAmountRequest> fees,

        // True: students who already have these fees, paid nothing and have no amount of
        // their own get the new amounts and due dates. Left out means false.
        Boolean updateUnpaid

) {
}
