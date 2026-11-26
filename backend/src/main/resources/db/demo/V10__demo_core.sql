-- Disposable development fixtures only. The three demo identities use the same test password.
INSERT INTO customer(id,email,password_hash,name,dob,contact) VALUES
    (1001,'aarav.sharma@example.com','$2a$10$60QUk6zmr0CksuUnS6a82.IojZ9Y2/99emghaEv5H7eKks9/c8B92','Aarav Sharma','1990-04-15','9876501001'),
    (1002,'meera.iyer@example.com','$2a$10$60QUk6zmr0CksuUnS6a82.IojZ9Y2/99emghaEv5H7eKks9/c8B92','Meera Iyer','1985-09-22','9876501002'),
    (1003,'rohan.verma@example.com','$2a$10$60QUk6zmr0CksuUnS6a82.IojZ9Y2/99emghaEv5H7eKks9/c8B92','Rohan Verma','2000-01-10','9876501003');
INSERT INTO insurance_product(id,code,name,type,term_months,frequency,premium,sum_insured,min_age,max_age) VALUES
    (201,'HD-TERM-001','HealthDekho Secure Term','TERM',240,'MONTHLY',1250,5000000,18,60),
    (202,'HD-HEALTH-001','HealthDekho Family Health','HEALTH',12,'YEARLY',18000,1000000,18,65),
    (203,'HD-SAV-001','HealthDekho Smart Savings','SAVINGS',120,'QUARTERLY',7500,1500000,21,55);

INSERT INTO customer_policy(id,customer_id,product_id,number,code,name,type,term_months,frequency,premium,sum_insured,start_date,maturity_date,coverage_status)
SELECT s.id,s.owner,p.id,s.number,p.code,p.name,p.type,p.term_months,p.frequency,p.premium,p.sum_insured,
       DATE '2026-11-20',(DATE '2026-11-20'+ make_interval(months=>p.term_months))::date-1,'ACTIVE'
FROM (VALUES (3001,1001,201,'HDP-2026-0001'),(3002,1002,202,'HDP-2026-0002')) AS s(id,owner,product,number)
JOIN insurance_product p ON p.id=s.product;

INSERT INTO premium_installment(id,policy_id,sequence,due_date,grace_end,premium,principal_paid)
SELECT CASE WHEN n<=3 THEN 4000+n ELSE 4001+n END,3001,n,d,d+interval '1 month',1250,
       CASE n WHEN 1 THEN 1250 WHEN 2 THEN 500 ELSE 0 END
FROM generate_series(1,240) AS g(n)
CROSS JOIN LATERAL (SELECT (DATE '2026-11-20'+make_interval(months=>n-1))::date AS d) AS due;
INSERT INTO premium_installment(id,policy_id,sequence,due_date,grace_end,premium,principal_paid)
VALUES (4004,3002,1,'2026-11-20','2026-12-20',18000,18000);

INSERT INTO premium_payment(id,installment_id,customer_id,reference,request_key,fingerprint,date,method,principal,penalty) VALUES
    (5001,4001,1001,'TXN-HD-000001','seed-1','seed-1','2026-11-20','UPI',1250,0),
    (5002,4002,1001,'TXN-HD-000002','seed-2','seed-2','2026-12-20','NET_BANKING',500,0),
    (5003,4004,1002,'TXN-HD-000003','seed-3','seed-3','2026-11-20','CARD',18000,0);

SELECT setval(pg_get_serial_sequence('customer','id'),1003);
SELECT setval(pg_get_serial_sequence('insurance_product','id'),203);
SELECT setval(pg_get_serial_sequence('customer_policy','id'),3002);
SELECT setval(pg_get_serial_sequence('premium_installment','id'),4241);
SELECT setval(pg_get_serial_sequence('premium_payment','id'),5003);
