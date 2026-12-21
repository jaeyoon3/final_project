package com.ssafy.enterprise.guide.ai;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;

@Service
@Profile("gms")
public class GuideCreationService {

    private final GuideGenerationService generator;
    private final ObjectProvider<GuidePersistenceService> persistence;
    private final boolean saveEnabled;

    public GuideCreationService(GuideGenerationService generator, ObjectProvider<GuidePersistenceService> persistence,
                                 @Value("${guide.persistence.enabled:false}") boolean saveEnabled) {
        this.generator = generator;
        this.persistence = persistence;
        this.saveEnabled = saveEnabled;
    }

    public ObjectNode create(GuideGenerationInput input) {
        return create(input, null);
    }

    public ObjectNode createOwned(GuideGenerationInput input, long ownerId) {
        return create(input, ownerId);
    }

    private ObjectNode create(GuideGenerationInput input, Long ownerId) {
        GuideInputValidator.validate(input);
        GuidePersistenceService store = null;
        if (saveEnabled || ownerId != null) {
            store = persistence.getIfAvailable();
            if (store == null) throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "MySQL persistence is not configured.");
            store.requireApplication(input == null ? null : input.applicationId());
        }
        // No transaction or application row lock is held during the external AI request.
        ObjectNode generated = ownerId == null ? generator.generate(input) : generator.generate(input, ownerId);
        if (store == null) return generated;
        try {
            return ownerId == null ? store.save(input.applicationId(), generated)
                    : store.saveOwned(input.applicationId(), input.userDocument().documentId(), ownerId, generated);
        }
        catch (DataAccessException | TransactionException exception) {
            // Includes transaction begin/commit errors raised outside the save method's body.
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Guide could not be saved to the database.");
        }
    }
}
