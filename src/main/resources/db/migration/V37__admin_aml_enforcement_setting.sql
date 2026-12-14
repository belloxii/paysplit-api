create table if not exists app_system_setting (
    setting_key varchar(120) primary key,
    boolean_value boolean not null,
    updated_by uuid null references app_user(id) on delete set null,
    updated_at timestamptz not null default now()
);

insert into app_system_setting (setting_key, boolean_value)
values ('KYC_AML_ENFORCEMENT_ENABLED', true)
on conflict (setting_key) do nothing;
