package com.talentflow_api.ifcam.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class IfcamCategoryConverter implements AttributeConverter<IfcamCategory, String> {

    @Override
    public String convertToDatabaseColumn(IfcamCategory attribute) {
        return attribute == null ? null : attribute.token();
    }

    @Override
    public IfcamCategory convertToEntityAttribute(String dbData) {
        return dbData == null ? null : IfcamCategory.fromToken(dbData);
    }
}
