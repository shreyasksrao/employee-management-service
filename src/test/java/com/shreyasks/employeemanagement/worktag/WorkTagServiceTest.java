package com.shreyasks.employeemanagement.worktag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WorkTagServiceTest {

  @Test
  void normalizesConfiguredTagNamesAndDescriptions() {
    WorkTagService service = new WorkTagService(new StubWorkTagRepository());

    WorkTag tag = service.create(new WorkTagRequest(" Engineering ", " Product work "));

    assertThat(tag.getName()).isEqualTo("engineering");
    assertThat(tag.getDescription()).isEqualTo("Product work");
  }

  private static final class StubWorkTagRepository extends WorkTagRepository {

    private StubWorkTagRepository() {
      super(null);
    }

    @Override
    public WorkTag create(WorkTag value) {
      return value;
    }
  }
}
