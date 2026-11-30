package com.example.todoapp;

import java.util.HashMap;
import java.util.Map;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TodoFilterTests {
    @Test
    void sortingUsesAllowedColumnsAndStableTieBreaker() throws Exception {
        Configuration configuration = new Configuration();
        try (var stream = Resources.getResourceAsStream("mapper/TodoMapper.xml")) {
            new XMLMapperBuilder(stream, configuration, "mapper/TodoMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement("com.example.todoapp.TodoMapper.searchPage");
        for (String field : new String[] {"title", "category", "priority", "completed", "deadline", "invalid"}) {
            for (String direction : new String[] {"asc", "desc"}) {
                String column = field.equals("deadline") || field.equals("invalid")
                        ? "(due_date IS NULL) ASC, due_date" : field;
                String sql = statement.getBoundSql(Map.of("sortBy", field, "order", direction))
                        .getSql().replaceAll("\\s+", " ");
                assertTrue(sql.contains("ORDER BY pinned DESC, " + column + " " + direction.toUpperCase() + " , id ASC"), sql);
                assertTrue(sql.contains("LIMIT ? OFFSET ?"));
            }
        }
    }
    @Test
    void filtersApplyToBothRowsAndCountIncludingIncompleteStatus() throws Exception {
        Configuration configuration = new Configuration();
        try (var stream = Resources.getResourceAsStream("mapper/TodoMapper.xml")) {
            new XMLMapperBuilder(stream, configuration, "mapper/TodoMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
        Map<String, Object> filters = new HashMap<>();
        filters.put("category", "デザイン");
        filters.put("priority", 1);
        filters.put("completed", false);
        for (String statement : new String[] {"searchPage", "countSearch"}) {
            var mapped = configuration.getMappedStatement("com.example.todoapp.TodoMapper." + statement);
            var bound = mapped.getBoundSql(filters);
            String sql = bound.getSql().replaceAll("\\s+", " ");
            assertTrue(sql.contains("user_id = ?"));
            assertTrue(sql.contains("category = ?"));
            assertTrue(sql.contains("priority = ?"));
            assertTrue(sql.contains("completed = ?"));
            filters.remove("priority");
            filters.remove("completed");
            String cleared = mapped.getBoundSql(filters).getSql();
            assertFalse(cleared.contains("AND priority ="));
            assertFalse(cleared.contains("AND completed ="));
            filters.put("priority", 1);
            filters.put("completed", false);
        }
    }
    @Test
    void listDefaultsToIncompleteAndCombinesCheckboxWithExistingFilters() throws Exception {
        TodoService service = org.mockito.Mockito.mock(TodoService.class);
        org.mockito.Mockito.when(service.search(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.nullable(Boolean.class), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(org.springframework.data.domain.Page.empty());
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new HomeController(service))
                .setViewResolvers(new org.springframework.web.servlet.view.InternalResourceViewResolver("/templates/", ".html"))
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver(),
                        new org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver())
                .build();
        for (String checked : new String[] {"", "false", "true"}) {
            var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/todos")
                    .param("keyword", "report").param("category", "その他").param("order", "desc")
                    .param("sortBy", "completed");
            if (!checked.isEmpty()) request.param("showCompleted", checked);
            mvc.perform(request)
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model()
                            .attribute("showCompleted", checked.equals("true")))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model()
                            .attribute("sortBy", checked.equals("true") ? "completed" : "deadline"));
        }
        org.mockito.Mockito.verify(service, org.mockito.Mockito.times(2)).search(
                org.mockito.ArgumentMatchers.eq("report"), org.mockito.ArgumentMatchers.eq("その他"),
                org.mockito.ArgumentMatchers.eq("desc"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(Boolean.FALSE), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(service).search(
                org.mockito.ArgumentMatchers.eq("report"), org.mockito.ArgumentMatchers.eq("その他"),
                org.mockito.ArgumentMatchers.eq("desc"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any());
    }
}
