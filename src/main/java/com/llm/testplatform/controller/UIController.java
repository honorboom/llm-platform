package com.llm.testplatform.controller;

import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.service.RunService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;
import java.util.Optional;

/**
 * Web UI 控制器
 */
@Controller
@RequestMapping("/ui")
@Slf4j
public class UIController {

    private final RunService runService;

    public UIController(RunService runService) {
        this.runService = runService;
    }

    @GetMapping("/runs")
    public String listRuns(Model model) {
        // 简化版本：显示所有运行（生产环境应分页）
        // List<Run> runs = runService.getAllRuns();
        // model.addAttribute("runs", runs);
        return "runs";
    }

    @GetMapping("/runs/{id}")
    public String showRunDetail(@PathVariable String id, Model model) {
        Optional<Run> runOpt = runService.getRunById(id);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();
            List<StepResult> steps = runService.getStepResults(id);
            model.addAttribute("run", run);
            model.addAttribute("steps", steps);
            return "run-detail";
        } else {
            return "redirect:/ui/runs";
        }
    }
}
