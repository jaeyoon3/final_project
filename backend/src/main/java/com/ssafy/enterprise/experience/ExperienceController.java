package com.ssafy.enterprise.experience;

import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/experiences")
@SecurityRequirement(name="memberJwt")
@Tag(name="AI 경험 정리 및 경험 보관함")
public class ExperienceController {
    private final ExperienceService experiences;
    private final ExperienceInterview interview;
    public ExperienceController(ExperienceService experiences,ExperienceInterview interview){this.experiences=experiences;this.interview=interview;}
    private long owner(Principal principal){return Long.parseLong(principal.getName());}
    @GetMapping public List<ExperienceService.Entry> list(Principal p,@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="") String company){return experiences.search(owner(p),keyword,company);}
    @GetMapping("/{id}") public ExperienceService.Entry get(Principal p,@PathVariable long id){return experiences.get(owner(p),id);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public ExperienceService.Entry create(Principal p,@RequestBody ExperienceService.Draft draft){return experiences.create(owner(p),draft);}
    @PutMapping("/{id}") public ExperienceService.Entry update(Principal p,@PathVariable long id,@RequestBody ExperienceService.Draft draft){return experiences.update(owner(p),id,draft);}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(Principal p,@PathVariable long id){experiences.delete(owner(p),id);}
    @PostMapping("/interview/next") public ExperienceInterview.Next next(@RequestBody ExperienceInterview.Input input){return interview.next(input);}
}
