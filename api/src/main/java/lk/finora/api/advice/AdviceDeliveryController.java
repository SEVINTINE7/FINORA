package lk.finora.api.advice;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lk.finora.api.common.error.ApiException;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/advice")
public class AdviceDeliveryController {
    private final AdviceDeliveryService service;
    public record Rating(int rating) {}

    public AdviceDeliveryController(AdviceDeliveryService service) { this.service = service; }

    @GetMapping
    public AdviceDeliveryRepository.Delivered get(@RequestParam String month, @RequestParam String mode,
                                                  @RequestParam(required = false) Long goalId) {
        return service.get(month, mode, goalId);
    }

    /** T80.9/D87: regenerates a completed month's advice (3 per month, shared across focus goals). */
    @PostMapping("/refresh")
    public AdviceDeliveryRepository.Delivered refresh(@RequestParam String month, @RequestParam String mode,
                                                      @RequestParam(required = false) Long goalId) {
        return service.refresh(month, mode, goalId);
    }

    /** T80.9/D87: earlier (replaced) versions of a month's advice for this focus goal, newest first. */
    @GetMapping("/earlier")
    public java.util.List<AdviceDeliveryRepository.Earlier> earlier(@RequestParam String month, @RequestParam String mode,
                                                                   @RequestParam(required = false) Long goalId) {
        return service.earlier(month, mode, goalId);
    }

    /** D87 Home pop-up: {month, show} for last month. */
    @GetMapping("/notice")
    public AdviceDeliveryService.Notice notice() { return service.notice(); }

    @PostMapping("/notice")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void noticeShown(@RequestBody JsonNode body) {
        JsonNode month = body.path("month");
        if (!body.isObject() || body.size() != 1 || !month.isString()) throw ApiException.badRequest("month is required");
        service.noticeShown(month.asString());
    }

    @PostMapping("/{id}/rating")
    @ResponseStatus(HttpStatus.CREATED)
    public Rating rate(@PathVariable long id, @RequestBody JsonNode body) {
        JsonNode score = body.path("rating");
        if (!body.isObject() || body.size() != 1 || !score.isIntegralNumber() || !score.canConvertToInt()) {
            throw ApiException.badRequest("rating must be an integer from 1 to 5");
        }
        int value = score.intValue();
        service.rate(id, value);
        return new Rating(value);
    }
}
