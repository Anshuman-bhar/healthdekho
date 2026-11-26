-- Historical sample requests, not live provider responses. Persist sanitized goals only.
insert into ai_recommendation_request(id,customer_id,calculated_age,prompt_context,model,prompt_version,created_at,outcome)
select s.id,s.owner_id,s.age,jsonb_build_object(
    'type',s.preference,'termMonths',s.months,'goalTypes',jsonb_build_array(s.preference),
    'candidates',(select jsonb_agg(jsonb_build_object('code',p.code,'type',p.type,'termMonths',p.term_months)
        order by p.code) from insurance_product p where p.active and s.age between p.min_age and p.max_age)),
    'configured-chat-model/deployment-v1','rec-v1',s.requested_at,'SUCCESS'
from (values
    (6001,1001,36,'TERM',240,timestamptz '2026-11-20 10:15:00+05:30'),
    (6002,1003,26,'HEALTH',12,timestamptz '2026-11-20 10:30:00+05:30')
) s(id,owner_id,age,preference,months,requested_at);

insert into ai_recommendation_item(id,request_id,product_id,rank,rationale,suitability,selected_for_registration)
values
    (7001,6001,201,1,'Long-term protection aligned with income-replacement goal.','HIGH',true),
    (7002,6001,203,2,'Savings option supports a secondary wealth goal.','MEDIUM',false),
    (7003,6002,202,1,'Annual family health cover matches stated preference.','HIGH',false);

select setval(pg_get_serial_sequence('ai_recommendation_request','id'),6002);
select setval(pg_get_serial_sequence('ai_recommendation_item','id'),7003);
