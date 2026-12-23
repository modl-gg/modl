package gg.modl.backend.infrastructure.web;

import gg.modl.backend.infrastructure.util.UuidUtils;
import java.beans.PropertyEditorSupport;

final class CanonicalUuidEditor extends PropertyEditorSupport {
    @Override
    public void setAsText(String text) {
        setValue(UuidUtils.requireCanonical(text));
    }
}
