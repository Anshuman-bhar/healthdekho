# Proposed AWS Deployment Topology

> **PROPOSED, NOT DEPLOYED.** Nothing in this document exists in AWS. The repository contains no infrastructure code (no Terraform, CloudFormation or CDK), and CI is GitHub Actions build and test only (never run on GitHub). Today the system runs locally (Spring Boot, Vite, and the Docker Compose stack of PostgreSQL, backend and nginx frontend). This is a design sketch written on 2026-11-24, after the implementation, to guide a future deployment. Since then the **application side of Bedrock has been implemented** (Spring AI Converse, default AWS credentials chain, live-verified from a developer machine in `ap-south-1`; see [ADR-008](adr/ADR-008-amazon-bedrock-target-provider.md)) and Dockerfiles exist and have been **built and run locally with Docker Compose** (not pushed to any registry or deployed). No Secrets Manager entries, CloudWatch dashboards or alarms, ECS, ALB, RDS, S3, CloudFront or IAM roles have been created. No cost, capacity or compliance analysis was done.

## Goals

- Serve the React SPA and the API from **one origin** (the SPA uses the relative base `/api/v1`).
- Keep the database and backend off the public internet.
- No long-lived secrets in the repo or images; AWS access through IAM roles.
- Keep the AI call on private networking, with least-privilege access to the model.

## Diagram

```mermaid
flowchart TB
  user([Customer browser]) -->|HTTPS| cf[CloudFront distribution with ACM certificate]

  subgraph edge[Edge]
    cf
    s3[(S3 bucket: built SPA, private, origin access control)]
  end
  cf -->|default behavior, SPA fallback to index.html| s3
  cf -->|/api/* behavior, no caching, forwards Authorization and Idempotency-Key| alb

  subgraph vpc[VPC, 2 Availability Zones]
    subgraph pub[Public subnets]
      alb[Application Load Balancer, HTTPS listener, SG allows CloudFront only]
    end
    subgraph priv[Private subnets]
      svc[ECS Fargate service: Spring Boot container, desired count 2]
      rds[(RDS PostgreSQL, Multi-AZ, encrypted)]
      vpce_bedrock[VPC interface endpoint: bedrock-runtime]
      vpce_sm[VPC interface endpoint: Secrets Manager]
      vpce_logs[VPC interface endpoint: CloudWatch Logs]
      vpce_ecr[VPC endpoints: ECR api and dkr, S3 gateway]
    end
    alb -->|HTTP 8080| svc
    svc -->|JDBC TLS 5432| rds
    svc --> vpce_bedrock
    svc --> vpce_sm
    svc --> vpce_logs
  end

  vpce_bedrock --> bedrock[Amazon Bedrock foundation model]
  vpce_sm --> sm[Secrets Manager: DB password, JWT_KEY]
  vpce_logs --> cw[CloudWatch Logs, metrics and alarms]
  ecr[(ECR image repository)] -.-> svc
  gha[GitHub Actions] -.->|push image, upload SPA, deploy| ecr
  gha -.-> s3
```

## Components

| Concern | Proposed choice | Notes |
| --- | --- | --- |
| SPA hosting | S3 (private) behind CloudFront | Build with `npm run build`; configure an SPA fallback (403/404 to `/index.html`) as the frontend README requires |
| API routing | CloudFront behavior `/api/*` to the ALB | One origin removes the need for browser CORS; keep `FRONTEND_ORIGIN` set to the public origin anyway. Disable caching for `/api/*`; forward `Authorization` and `Idempotency-Key` |
| TLS | ACM certificate on CloudFront; HTTPS between CloudFront and ALB | The README requires HTTPS in deployment |
| Compute | ECS Fargate (or an equivalent container service) | `backend/Dockerfile` exists and has been **built and run locally** (multi-stage Maven build, Java 21 JRE, non-root user uid 10001, port 8080; about 636 MB), but has not been pushed to a registry or run on AWS. Stateless (JWT), so any replica count works. In containers the AWS credentials are currently passed as environment variables; on ECS use a task role instead |
| Database | RDS for PostgreSQL, Multi-AZ, encrypted, private subnets | Version to match CI (PostgreSQL 18) only if RDS supports it at the time; otherwise align the CI image with the chosen RDS version |
| Schema migration | Flyway runs at application start | The database role then needs DDL rights; alternatively run Flyway as a separate one-off task. Decide before first deployment. **Do not activate the `demo` profile** |
| Secrets | Secrets Manager: DB password and `JWT_KEY` (Base64, at least 32 random bytes) | Injected into the task as environment variables at launch by the task execution role; never baked into the image |
| AI | Bedrock via the `bedrock-runtime` VPC endpoint | The application already reads `AWS_REGION` and `BEDROCK_MODEL_ID` and takes credentials from the default provider chain, so the ECS task role needs no code change. No API key exists in the application (the old `AI_API_KEY` is gone). The VPC endpoint and task role are proposals only |
| Logging and metrics | CloudWatch Logs, ALB and ECS metrics, alarms on 5xx and unhealthy targets | `spring-boot-starter-actuator` is in the pom but only the `health` endpoint is exposed; no application metrics are published and no dashboards or alarms exist |
| Health check | ALB target group | `GET /actuator/health` (and `/actuator/health/**`) is unauthenticated and is used by the Compose health check; the ALB target group could use it. The CI job still treats `GET /api/v1/me` returning **401** as "up" |
| Egress | Prefer VPC endpoints over NAT | Required endpoints: ECR, S3 gateway, CloudWatch Logs, Secrets Manager, bedrock-runtime |
| Edge protection | AWS WAF on CloudFront (optional) | The code has no rate limiting or login throttling, so edge rules are the only place to add it today |

## IAM (least privilege)

| Role | Permissions |
| --- | --- |
| ECS task execution role | Pull from ECR, write to the log group, read only the two named secrets |
| ECS task role (application) | `bedrock:InvokeModel` on the exact model or inference-profile ARN(s) in use; nothing else. Add `bedrock:InvokeModelWithResponseStream` only if streaming is introduced |
| CI deploy role (GitHub OIDC) | Push to the ECR repository, sync the SPA bucket, update the ECS service, invalidate CloudFront. No static AWS keys in GitHub secrets |

Example policy statement for the task role (resource ARN is a placeholder, to be filled at implementation time):

```json
{
  "Effect": "Allow",
  "Action": "bedrock:InvokeModel",
  "Resource": "arn:aws:bedrock:<region>::foundation-model/<model-id>"
}
```

## Network and security rules

- RDS security group accepts 5432 only from the ECS service security group.
- ECS service security group accepts 8080 only from the ALB security group; the ALB accepts traffic only from CloudFront (managed prefix list plus an origin custom header check).
- The Bedrock and Secrets Manager endpoints use private DNS and security groups allowing 443 from the ECS service.
- Customer contact data and DOB stay in RDS; the only data sent to the model is the sanitized prompt context (type, term, goal types, age band, candidate codes) described in `docs/model/ai-schema.md`.

## Environment variables on AWS (names from `application.properties`)

`DB_URL`, `DB_USER`, `DB_PASSWORD` (secret), `JWT_KEY` (secret), `FRONTEND_ORIGIN`, `BUSINESS_ZONE`, `SPRING_PROFILES_ACTIVE` (not `demo`), and for Bedrock `AWS_REGION`, `BEDROCK_MODEL_ID`, optionally `BEDROCK_MAX_TOKENS` (default 600) and `AI_DAILY_LIMIT_PER_CUSTOMER` (default 20). AWS credentials are not configured as variables on AWS; the task role supplies them.

## Open questions

- Which AWS region for deployment, and which Bedrock model or inference profile? The live checks used `apac.amazon.nova-lite-v1:0` in `ap-south-1`; whether the same profile is approved and permitted for a task role is not verified. Cross-region inference profiles may need `bedrock:InvokeModel` on more than one resource ARN (not verified here).
- Single environment or separate staging and production accounts?
- Flyway at startup versus a separate migration task; RDS engine version versus the PostgreSQL 18 used in CI.
- Backup, retention and recovery targets for payment records; none are defined.
- Whether Spring Boot 3.5 and Spring AI 1.1.0 stay pinned (reported past open-source support for Boot 3.5) before first deployment.
- Observability beyond logs and the health endpoint (metrics, dashboards, alarms are all absent).
