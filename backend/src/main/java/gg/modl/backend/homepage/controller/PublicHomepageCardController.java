package gg.modl.backend.homepage.controller;

import gg.modl.backend.homepage.service.HomepageCardService;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.proto.modl.v1.PublicHomepageCardsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_HOMEPAGE_CARDS)
@RequiredArgsConstructor
public class PublicHomepageCardController {
    private final HomepageCardService cardService;
    private final HomepageProtoMapper mapper;

    @GetMapping
    public ResponseEntity<PublicHomepageCardsResponse> getCards() {
        return ResponseEntity.ok(mapper.toPublicCardsResponse(cardService.getVisibleCardsEnrichedWithArticles()));
    }
}
