package com.ssafy.enterprise.experience;

import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/experiences/guide-interviews")
@Tag(name="가이드 기반 경험 인터뷰")
@SecurityRequirement(name="memberJwt")
public class GuideInterviewController {
    private final GuideInterviewService service;
    public GuideInterviewController(GuideInterviewService service){this.service=service;}
    private long owner(Principal p){return Long.parseLong(p.getName());}
    @GetMapping("/candidates")
    public List<GuideInterviewQuestions.Candidate> candidates(Principal p,@RequestParam long guideId){return service.candidates(owner(p),guideId);}
    @GetMapping
    public List<GuideInterviewService.Session> list(Principal p,@RequestParam long guideId){return service.list(owner(p),guideId);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public GuideInterviewService.Session start(Principal p,@RequestBody GuideInterviewService.Start body){return service.start(owner(p),body);}
    @GetMapping("/{id}")
    public GuideInterviewService.Session get(Principal p,@PathVariable long id){return service.get(owner(p),id);}
    @PostMapping("/{id}/answer")
    public GuideInterviewService.Session answer(Principal p,@PathVariable long id,@RequestBody GuideInterviewService.Answer body){return service.answer(owner(p),id,body);}
    @PostMapping("/{id}/confirm")
    public GuideInterviewService.Session confirm(Principal p,@PathVariable long id,@RequestBody GuideInterviewService.Confirm body){return service.confirm(owner(p),id,body);}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Principal p,@PathVariable long id){service.delete(owner(p),id);}
}
