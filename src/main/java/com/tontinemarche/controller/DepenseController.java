package com.tontinemarche.controller;

import com.tontinemarche.dto.DepenseDto;
import com.tontinemarche.service.DepenseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/depenses")
@RequiredArgsConstructor
public class DepenseController {

    private final DepenseService depenseService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE', 'CAISSIER', 'AUDITEUR')")
    public List<DepenseDto> findAll(@RequestParam(required = false) Long agenceId) {
        return depenseService.findAll(agenceId);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE', 'CAISSIER')")
    public DepenseDto create(@Valid @RequestBody DepenseDto dto) {
        return depenseService.create(dto);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE')")
    public DepenseDto modifier(@PathVariable Long id, @Valid @RequestBody DepenseDto dto) {
        return depenseService.modifier(id, dto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE')")
    public void supprimer(@PathVariable Long id) {
        depenseService.supprimer(id);
    }

    public record Annulation(@jakarta.validation.constraints.NotBlank
                             @jakarta.validation.constraints.Size(max = 255) String motif) {}

    @PatchMapping("/{id}/annuler")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE')")
    public DepenseDto annuler(@PathVariable Long id, @Valid @RequestBody Annulation demande) {
        return depenseService.annuler(id, demande.motif());
    }

    @PatchMapping("/{id}/valider")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN_AGENCE', 'CAISSIER')")
    public DepenseDto valider(@PathVariable Long id) {
        return depenseService.valider(id);
    }
}
