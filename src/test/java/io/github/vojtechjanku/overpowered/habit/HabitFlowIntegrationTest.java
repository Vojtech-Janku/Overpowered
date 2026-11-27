package io.github.vojtechjanku.overpowered.habit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public class HabitFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void getStarterHabitsReturnsHabitsOfTheUsersClass() throws Exception {
    
    
    }

}