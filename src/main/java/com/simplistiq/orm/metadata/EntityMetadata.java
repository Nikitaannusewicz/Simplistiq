package com.simplistiq.orm.metadata;

import com.simplistiq.orm.annotation.Id;
import com.simplistiq.orm.annotation.Table;
import com.simplistiq.orm.annotation.Column;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Arrays;

import java.util.HashMap;

public class EntityMetadata<T> {
    private final Class<T> entityClass;
    private String tableName;
    private Field primaryKeyField;
    private Map<Field, String> fieldToColumnMap; 
    private List<Field> allFields;
    
    public EntityMetadata(Class<T> entityClass) {
        this.entityClass = entityClass;
        this.fieldToColumnMap = new HashMap<>();
        this.init();
    }
    
    private void init() {
        Table tableAnnotation = entityClass.getAnnotation(Table.class);
        if (tableAnnotation == null) {
            throw new IllegalArgumentException(
                "Class " + entityClass.getName() + " must be annotated with @Table"
            );
        }
        
        this.tableName = tableAnnotation.name();
        
        Field[] fields = entityClass.getDeclaredFields();
        this.allFields = Arrays.asList(fields);
        
        for (Field field: fields) {
            field.setAccessible(true);
            
            if (field.isAnnotationPresent(Id.class)) {
                if (this.primaryKeyField != null) {
                    throw new IllegalArgumentException("Entity " + entityClass.getName() + " has multiple @Id fields");
                }
                this.primaryKeyField = field;
            }
            
            if (field.isAnnotationPresent(Column.class)) {
                Column columnAnnotation = field.getAnnotation(Column.class);
                String columnName = columnAnnotation.getName();

                if (columnName == null || columnName.isEmpty()) {
                    columnName = field.getName();
                }
                
                fieldToColumnMap.put(field, columnName);
            }
        }

        if (this.primaryKeyField == null) {
            throw new IllegalArgumentException(
                "Entity " + entityClass.getName() + " must have a field marked with @Id"
            );
        }
    }
        
        
    public String getTableName() {
        return tableName;
    }
    
    public Field getPrimaryKeyField() {
        return primaryKeyField;
    }
    
    public String getPrimaryKeyColumnName() {
        return fieldToColumnMap.getOrDefault((primaryKeyField), primaryKeyField.getName());
    }
    
    public Field getFieldByName(String fieldName) {
        return allFields.stream()
            .filter(f -> f.getName().equals(fieldName))
            .findFirst()
            .orElse(null);
    }
    
    public List<Field> getAllFields() {
        return allFields;
    }
    
    public String getColumnName (Field field) {
        return fieldToColumnMap.getOrDefault((field), field.getName());
    }
    
    public Field getFieldByColumnName(String columnName) {
        return fieldToColumnMap.entrySet().stream()
            .filter(entry -> entry.getValue().equals(columnName))
            .map(Map.Entry::getKey)
            .findFirst()
            .orElse(null);
    }
    
    public Map<Field, String> getFieldToColumnMap() {
        return fieldToColumnMap;
    }
    
    public Class<T> getEntityClass() {
        return entityClass;
    }
}
