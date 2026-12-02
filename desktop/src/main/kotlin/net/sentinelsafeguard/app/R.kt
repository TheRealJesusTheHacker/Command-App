package net.sentinelsafeguard.app

// Desktop R shim: same ids shape the shared sources compile
// against on Android (MirrorNav's drawable table). Values are
// opaque ids on desktop — the desktop UI draws vector icons
// itself and never resolves these to Android resources.
object R {
    object drawable {
        const val ic_chevron_right: Int = 1000
        const val ic_nav_activity: Int = 1001
        const val ic_nav_admin: Int = 1002
        const val ic_nav_archive: Int = 1003
        const val ic_nav_assets: Int = 1004
        const val ic_nav_audit: Int = 1005
        const val ic_nav_automation: Int = 1006
        const val ic_nav_b3cops: Int = 1007
        const val ic_nav_b3dfield: Int = 1008
        const val ic_nav_b3money: Int = 1009
        const val ic_nav_b3ops: Int = 1010
        const val ic_nav_b4assess: Int = 1011
        const val ic_nav_b4cadmin: Int = 1012
        const val ic_nav_b4dimport: Int = 1013
        const val ic_nav_b4etax: Int = 1014
        const val ic_nav_b4fdesk: Int = 1015
        const val ic_nav_b4jops: Int = 1016
        const val ic_nav_backups: Int = 1017
        const val ic_nav_breachintel: Int = 1018
        const val ic_nav_cases: Int = 1019
        const val ic_nav_cf2assurance: Int = 1020
        const val ic_nav_cf2firmops: Int = 1021
        const val ic_nav_cf2reports: Int = 1022
        const val ic_nav_clientops: Int = 1023
        const val ic_nav_clients: Int = 1024
        const val ic_nav_collections: Int = 1025
        const val ic_nav_contract: Int = 1026
        const val ic_nav_danger: Int = 1027
        const val ic_nav_dashboard: Int = 1028
        const val ic_nav_dmarc: Int = 1029
        const val ic_nav_employees: Int = 1030
        const val ic_nav_engagements: Int = 1031
        const val ic_nav_firmpulse: Int = 1032
        const val ic_nav_forms: Int = 1033
        const val ic_nav_invites: Int = 1034
        const val ic_nav_invoices: Int = 1035
        const val ic_nav_knowledge: Int = 1036
        const val ic_nav_law: Int = 1037
        const val ic_nav_lawai: Int = 1038
        const val ic_nav_liveintel: Int = 1039
        const val ic_nav_members: Int = 1040
        const val ic_nav_myschedule: Int = 1041
        const val ic_nav_newsdesk: Int = 1042
        const val ic_nav_osint: Int = 1043
        const val ic_nav_oversight: Int = 1044
        const val ic_nav_overview: Int = 1045
        const val ic_nav_parts: Int = 1046
        const val ic_nav_pipelinepackets: Int = 1047
        const val ic_nav_portal_alert: Int = 1048
        const val ic_nav_portal_contracts: Int = 1049
        const val ic_nav_portal_documents: Int = 1050
        const val ic_nav_portal_feedback: Int = 1051
        const val ic_nav_portal_files: Int = 1052
        const val ic_nav_portal_history: Int = 1053
        const val ic_nav_portal_knowledge: Int = 1054
        const val ic_nav_portal_messages: Int = 1055
        const val ic_nav_portal_profile: Int = 1056
        const val ic_nav_portal_progress: Int = 1057
        const val ic_nav_portal_signoffs: Int = 1058
        const val ic_nav_portal_status: Int = 1059
        const val ic_nav_report: Int = 1060
        const val ic_nav_reviews: Int = 1061
        const val ic_nav_roles: Int = 1062
        const val ic_nav_schedule: Int = 1063
        const val ic_nav_search: Int = 1064
        const val ic_nav_security: Int = 1065
        const val ic_nav_sentinelnews: Int = 1066
        const val ic_nav_sessions: Int = 1067
        const val ic_nav_settings: Int = 1068
        const val ic_nav_signout: Int = 1069
        const val ic_nav_staffgear: Int = 1070
        const val ic_nav_threatintel: Int = 1071
        const val ic_nav_tickets: Int = 1072
        const val ic_nav_today: Int = 1073
        const val ic_nav_verified: Int = 1074
        const val ic_stat_glyph: Int = 1075
        // Added 2026-12-02 (Desktop 1.1.0): the phone parity
        // batches grew MirrorNav's table past this shim; the
        // desktop module had not been rebuilt since. Same
        // opaque-id doctrine as every entry above.
        const val ic_nav_dev: Int = 1076
        const val ic_nav_grievance: Int = 1077
        const val ic_nav_grievancequeue: Int = 1078
        const val ic_nav_onboarding: Int = 1079
        const val ic_nav_partners: Int = 1080
        const val ic_nav_portal_bookings: Int = 1081
        const val ic_nav_portal_my: Int = 1082
        const val ic_nav_portal_secrets: Int = 1083
        const val ic_nav_social: Int = 1084
        const val ic_nav_stripefin: Int = 1085
        const val ic_nav_subjobs: Int = 1086
        const val ic_nav_svcplans: Int = 1087
        const val sentinel_logo: Int = 90001
    }
    object string {
    }
}
