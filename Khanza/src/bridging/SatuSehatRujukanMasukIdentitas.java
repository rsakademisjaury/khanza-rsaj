package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;

/** Identitas kartu saja; tidak memuat seluruh data klinis/detail pasien. */
final class SatuSehatRujukanMasukIdentitas {
    interface Sumber {
        JsonNode carePlan(String reference) throws Exception;
        JsonNode serviceRequests(String patientId,String encounterId) throws Exception;
    }
    static final class Hasil {
        final String carePlanId,nomorRujukan;
        Hasil(String carePlanId,String nomorRujukan){this.carePlanId=carePlanId;this.nomorRujukan=nomorRujukan;}
    }
    private SatuSehatRujukanMasukIdentitas(){}

    static String carePlanId(JsonNode task,JsonNode carePlan){
        String id=carePlan==null?"":carePlan.path("id").asText();
        return id.isEmpty()?referenceOfType(task.path("basedOn"),"CarePlan"):id;
    }

    static Hasil baca(JsonNode task,JsonNode carePlan,String owner,Sumber source)throws Exception{
        String cpId=carePlanId(task,carePlan);
        String patient=id(task.path("for"),"Patient"),encounter=id(task.path("encounter"),"Encounter");
        if(carePlan==null&&!cpId.isEmpty()&&(patient.isEmpty()||encounter.isEmpty()))carePlan=source.carePlan("CarePlan/"+cpId);
        if(carePlan!=null){
            if(patient.isEmpty())patient=id(carePlan.path("subject"),"Patient");
            if(encounter.isEmpty())encounter=id(carePlan.path("encounter"),"Encounter");
        }
        if(patient.isEmpty()||encounter.isEmpty())return new Hasil(cpId,"");
        JsonNode bundle=source.serviceRequests(patient,encounter);
        JsonNode sr=pilih(bundle,task,cpId,owner,patient,encounter);
        if(sr==null)return new Hasil(cpId,"");
        if(cpId.isEmpty())cpId=referenceOfType(sr.path("basedOn"),"CarePlan");
        return new Hasil(cpId,nomorRujukan(sr));
    }

    /** Dua rujukan berbeda pada encounter yang sama tidak boleh saling tertukar. */
    static JsonNode pilih(JsonNode bundle,JsonNode task,String cpId,String owner,String patient,String encounter){
        if(bundle==null)return null;
        JsonNode best=null;int bestScore=-1;boolean ambiguous=false;
        String taskId=task.path("id").asText(),requester=id(task.path("requester"),"Organization");
        for(JsonNode entry:bundle.path("entry")){
            JsonNode sr=entry.path("resource");if(!"ServiceRequest".equals(sr.path("resourceType").asText()))continue;
            String status=sr.path("status").asText();if("revoked".equals(status)||"entered-in-error".equals(status))continue;
            String srPatient=id(sr.path("subject"),"Patient"),srEncounter=id(sr.path("encounter"),"Encounter");
            if((!srPatient.isEmpty()&&!patient.equals(srPatient))||(!srEncounter.isEmpty()&&!encounter.equals(srEncounter)))continue;
            String srCp=referenceOfType(sr.path("basedOn"),"CarePlan"),srOrg=id(sr.path("requester"),"Organization");
            if(!cpId.isEmpty()&&!srCp.isEmpty()&&!contains(sr.path("basedOn"),"CarePlan",cpId))continue;
            boolean cpMatch=!cpId.isEmpty()&&contains(sr.path("basedOn"),"CarePlan",cpId);
            boolean taskMatch=!taskId.isEmpty()&&(contains(sr.path("supportingInfo"),"Task",taskId)||contains(sr.path("basedOn"),"Task",taskId));
            boolean hasTaskLink=!referenceOfType(sr.path("supportingInfo"),"Task").isEmpty()||!referenceOfType(sr.path("basedOn"),"Task").isEmpty();
            if(hasTaskLink&&!taskMatch)continue;
            boolean toOwner=!owner.isEmpty()&&contains(sr.path("performer"),"Organization",owner);
            boolean hasOwner=sr.path("performer").isArray()&&sr.path("performer").size()>0;
            if(hasOwner&&!toOwner)continue;
            if(!requester.isEmpty()&&!srOrg.isEmpty()&&!requester.equals(srOrg))continue;
            if(!cpMatch&&!taskMatch&&(!referral(sr)||!toOwner||!cpId.isEmpty()))continue;
            int score=taskMatch?2:cpMatch?1:0;
            if(score>bestScore){best=sr;bestScore=score;ambiguous=false;}
            else if(score==bestScore&&(best==null||!best.equals(sr)))ambiguous=true;
        }
        return ambiguous?null:best;
    }

    static String nomorRujukan(JsonNode sr){
        for(JsonNode identifier:sr.path("identifier")){
            String system=identifier.path("system").asText().toLowerCase(Locale.ROOT),value=identifier.path("value").asText().trim();
            if(!value.isEmpty()&&system.contains("referral-number")&&!system.contains("pcare"))return value;
        }
        return "";
    }
    private static boolean referral(JsonNode sr){
        for(JsonNode category:sr.path("category"))if(coding(category,"3457005"))return true;
        return coding(sr.path("code"),SatuSehatRujukanIGDRanapApi.IGD_CARE_CODE)||coding(sr.path("code"),SatuSehatRujukanIGDRanapApi.RANAP_CARE_CODE);
    }
    private static boolean coding(JsonNode value,String code){for(JsonNode c:value.path("coding"))if(code.equals(c.path("code").asText()))return true;return false;}
    private static String referenceOfType(JsonNode refs,String type){
        if(refs.isArray()){for(JsonNode ref:refs){String value=id(ref,type);if(!value.isEmpty())return value;}return "";}
        return id(refs,type);
    }
    private static boolean contains(JsonNode refs,String type,String expected){
        if(refs.isArray()){for(JsonNode ref:refs)if(expected.equals(id(ref,type)))return true;return false;}
        return expected.equals(id(refs,type));
    }
    private static String id(JsonNode ref,String type){
        String text=ref.isTextual()?ref.asText():ref.path("reference").asText();
        String[] parts=text.split("/");for(int i=0;i+1<parts.length;i++)if(type.equals(parts[i]))return parts[i+1];return "";
    }
}
