package com.videogenagent.workflow.client;

import com.videogenagent.common.api.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@FeignClient(name = "videogenagent-asset", path = "/asset")
public interface AssetClient {

    @PostMapping("/image")
    R<Map<String, String>> image(@RequestBody Map<String, String> body);

    @PostMapping("/video")
    R<Map<String, Object>> video(@RequestBody Map<String, Object> body);
}
