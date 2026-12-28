package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.ApprovePromotionRequest;
import com.example.evergreenschool.dto.ClassPromotionResponse;
import com.example.evergreenschool.dto.PromotionRequest;
import com.example.evergreenschool.dto.PromotionResponse;
import com.example.evergreenschool.dto.PromotionSummaryResponse;
import com.example.evergreenschool.dto.ReturnPromotionRequest;
import com.example.evergreenschool.security.ExamActor;

import java.util.List;

public interface PromotionService {

    ClassPromotionResponse getClass(Long schoolId, Long classId, ExamActor actor);

    List<PromotionSummaryResponse> getClasses(Long schoolId, Long yearId);

    PromotionResponse request(
            Long schoolId, Long classId, ExamActor actor, PromotionRequest request);

    PromotionResponse approve(
            Long schoolId, Long classId, ExamActor actor, ApprovePromotionRequest request);

    void returnRequest(
            Long schoolId, Long classId, ExamActor actor, ReturnPromotionRequest request);
}
