-- MySkills: shared skill catalog, each employee's self-declared proficiency board, and the profile review stamp.
-- Additive only. Seeds are idempotent (ON CONFLICT DO NOTHING).

CREATE TABLE IF NOT EXISTS skill_categories (
    id            uuid PRIMARY KEY,
    name          varchar(100) NOT NULL UNIQUE,
    slug          varchar(100) NOT NULL UNIQUE,
    display_order integer      NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS skills (
    id                 uuid PRIMARY KEY,
    category_id        uuid         NOT NULL REFERENCES skill_categories (id) ON DELETE CASCADE,
    name               varchar(100) NOT NULL,
    normalized_name    varchar(100) NOT NULL UNIQUE,
    is_custom          boolean      NOT NULL DEFAULT FALSE,
    created_by_user_id uuid REFERENCES app_users (id) ON DELETE SET NULL,
    created_at         timestamp(6) with time zone NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_skills_category ON skills (category_id);

CREATE TABLE IF NOT EXISTS employee_skills (
    id                uuid PRIMARY KEY,
    employee_id       uuid        NOT NULL REFERENCES employees (id) ON DELETE CASCADE,
    skill_id          uuid        NOT NULL REFERENCES skills (id) ON DELETE RESTRICT,
    proficiency_level varchar(20) NOT NULL
        CHECK (proficiency_level IN ('TRAINING', 'PRACTICAL', 'MASTER', 'EXPERT')),
    created_at        timestamp(6) with time zone NOT NULL DEFAULT NOW(),
    updated_at        timestamp(6) with time zone NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_employee_skills_employee_skill UNIQUE (employee_id, skill_id)
);

CREATE INDEX IF NOT EXISTS idx_employee_skills_employee ON employee_skills (employee_id);
CREATE INDEX IF NOT EXISTS idx_employee_skills_skill_level ON employee_skills (skill_id, proficiency_level);

ALTER TABLE employees ADD COLUMN IF NOT EXISTS skills_reviewed_at timestamp(6) with time zone;

INSERT INTO skill_categories (id, name, slug, display_order)
VALUES
    (gen_random_uuid(), 'AI & Machine Learning', 'ai-machine-learning', 10),
    (gen_random_uuid(), 'API Management', 'api-management', 20),
    (gen_random_uuid(), 'APIs & Web Services', 'apis-web-services', 30),
    (gen_random_uuid(), 'Backend Development', 'backend-development', 40),
    (gen_random_uuid(), 'Build & Dependency Management', 'build-dependency-management', 50),
    (gen_random_uuid(), 'CI/CD', 'ci-cd', 60),
    (gen_random_uuid(), 'Cloud Platforms', 'cloud-platforms', 70),
    (gen_random_uuid(), 'Containers & Orchestration', 'containers-orchestration', 80),
    (gen_random_uuid(), 'Databases (NoSQL)', 'databases-nosql', 90),
    (gen_random_uuid(), 'Databases (SQL)', 'databases-sql', 100),
    (gen_random_uuid(), 'Frontend Development', 'frontend-development', 110),
    (gen_random_uuid(), 'Messaging & Streaming', 'messaging-streaming', 120),
    (gen_random_uuid(), 'Security & Testing', 'security-testing', 130),
    (gen_random_uuid(), 'Version Control', 'version-control', 140)
ON CONFLICT DO NOTHING;

INSERT INTO skills (id, category_id, name, normalized_name, is_custom)
SELECT gen_random_uuid(), c.id, v.name, v.normalized_name, FALSE
FROM (VALUES
    ('ai-machine-learning', 'Python', 'python'),
    ('ai-machine-learning', 'LLM / Prompt Engineering', 'llm / prompt engineering'),
    ('ai-machine-learning', 'RAG', 'rag'),
    ('ai-machine-learning', 'Machine Learning', 'machine learning'),
    ('ai-machine-learning', 'TensorFlow', 'tensorflow'),
    ('ai-machine-learning', 'PyTorch', 'pytorch'),
    ('ai-machine-learning', 'Pandas', 'pandas'),
    ('api-management', 'Open API', 'open api'),
    ('api-management', 'Postman', 'postman'),
    ('api-management', 'Swagger UI', 'swagger ui'),
    ('api-management', 'API Gateway', 'api gateway'),
    ('api-management', 'Kong', 'kong'),
    ('apis-web-services', 'REST APIs', 'rest apis'),
    ('apis-web-services', 'GraphQL', 'graphql'),
    ('apis-web-services', 'SOAP', 'soap'),
    ('apis-web-services', 'Javax Servlet', 'javax servlet'),
    ('apis-web-services', 'JSON', 'json'),
    ('apis-web-services', 'YAML', 'yaml'),
    ('apis-web-services', 'gRPC', 'grpc'),
    ('backend-development', 'Java >= 8', 'java >= 8'),
    ('backend-development', 'Java Spring Boot', 'java spring boot'),
    ('backend-development', 'Java Spring Security', 'java spring security'),
    ('backend-development', 'Java Spring Batch', 'java spring batch'),
    ('backend-development', 'Java Spring Integration', 'java spring integration'),
    ('backend-development', 'Spring Data', 'spring data'),
    ('backend-development', 'Hibernate', 'hibernate'),
    ('backend-development', 'JPA', 'jpa'),
    ('backend-development', 'JSF', 'jsf'),
    ('backend-development', 'JSP', 'jsp'),
    ('backend-development', 'Microservices', 'microservices'),
    ('backend-development', 'Node.js', 'node.js'),
    ('backend-development', 'Kotlin', 'kotlin'),
    ('backend-development', 'C# / .NET', 'c# / .net'),
    ('build-dependency-management', 'Maven', 'maven'),
    ('build-dependency-management', 'Gradle', 'gradle'),
    ('build-dependency-management', 'npm', 'npm'),
    ('ci-cd', 'CI/CD', 'ci/cd'),
    ('ci-cd', 'GitHub Actions', 'github actions'),
    ('ci-cd', 'GitLab CI', 'gitlab ci'),
    ('ci-cd', 'Jenkins', 'jenkins'),
    ('ci-cd', 'SonarCloud', 'sonarcloud'),
    ('ci-cd', 'Argo CD', 'argo cd'),
    ('cloud-platforms', 'AWS', 'aws'),
    ('cloud-platforms', 'Azure', 'azure'),
    ('cloud-platforms', 'GCP', 'gcp'),
    ('cloud-platforms', 'Terraform', 'terraform'),
    ('containers-orchestration', 'Docker', 'docker'),
    ('containers-orchestration', 'Docker Compose', 'docker compose'),
    ('containers-orchestration', 'Kubernetes', 'kubernetes'),
    ('containers-orchestration', 'Helm', 'helm'),
    ('containers-orchestration', 'OpenShift', 'openshift'),
    ('databases-nosql', 'NoSQL', 'nosql'),
    ('databases-nosql', 'MongoDB', 'mongodb'),
    ('databases-nosql', 'Redis', 'redis'),
    ('databases-nosql', 'Elasticsearch', 'elasticsearch'),
    ('databases-nosql', 'Cassandra', 'cassandra'),
    ('databases-sql', 'SQL', 'sql'),
    ('databases-sql', 'MySQL', 'mysql'),
    ('databases-sql', 'PostgreSQL', 'postgresql'),
    ('databases-sql', 'Oracle SQL Developer', 'oracle sql developer'),
    ('databases-sql', 'Oracle Database', 'oracle database'),
    ('databases-sql', 'Flyway', 'flyway'),
    ('databases-sql', 'Liquibase', 'liquibase'),
    ('frontend-development', 'Angular', 'angular'),
    ('frontend-development', 'HTML', 'html'),
    ('frontend-development', 'CSS', 'css'),
    ('frontend-development', 'SCSS', 'scss'),
    ('frontend-development', 'TypeScript', 'typescript'),
    ('frontend-development', 'JavaScript', 'javascript'),
    ('frontend-development', 'RxJS', 'rxjs'),
    ('frontend-development', 'React', 'react'),
    ('frontend-development', 'Tailwind CSS', 'tailwind css'),
    ('messaging-streaming', 'Kafka', 'kafka'),
    ('messaging-streaming', 'RabbitMQ', 'rabbitmq'),
    ('messaging-streaming', 'ActiveMQ', 'activemq'),
    ('messaging-streaming', 'WebSockets', 'websockets'),
    ('security-testing', 'OAuth2 / OIDC', 'oauth2 / oidc'),
    ('security-testing', 'JWT', 'jwt'),
    ('security-testing', 'OWASP', 'owasp'),
    ('security-testing', 'JUnit / Vitest', 'junit / vitest'),
    ('security-testing', 'Mockito', 'mockito'),
    ('security-testing', 'Cypress', 'cypress'),
    ('security-testing', 'Playwright', 'playwright'),
    ('security-testing', 'Selenium', 'selenium'),
    ('version-control', 'GitHub', 'github'),
    ('version-control', 'GitLab', 'gitlab'),
    ('version-control', 'Git', 'git'),
    ('version-control', 'Bitbucket', 'bitbucket')
) AS v (category_slug, name, normalized_name)
JOIN skill_categories c ON c.slug = v.category_slug
ON CONFLICT DO NOTHING;
