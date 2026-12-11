package com.xjicloud.admin;

import com.xjicloud.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/training-settings")
public class TrainingSettingsController {
    private final TrainingSettingsService settings;
    public TrainingSettingsController(TrainingSettingsService settings) { this.settings = settings; }
    @GetMapping public ApiResponse<TrainingSettingsService.View> get() { return ApiResponse.ok(settings.view()); }
    @PutMapping public ApiResponse<TrainingSettingsService.View> save(@RequestBody TrainingSettingsService.Update request) {
        return ApiResponse.ok(settings.save(request));
    }
}
