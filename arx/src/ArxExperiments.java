import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import org.deidentifier.arx.*;
import org.deidentifier.arx.AttributeType.Hierarchy;
import org.deidentifier.arx.criteria.KAnonymity;
import org.deidentifier.arx.metric.Metric;

public class ArxExperiments {

    public static void main(String[] args) throws Exception {

        int[] kValues = {2, 5, 10, 20};

        String[] qis = {
            "age", "gender", "race", "time_in_hospital"
        };

        Path outputDir = Path.of("results");
        Files.createDirectories(outputDir);

        StringBuilder results = new StringBuilder();

        results.append(
            "k,status,total_rows,suppressed_rows," +
            "suppression_pct,age_level,gender_level," +
            "race_level,time_in_hospital_level," +
            "information_loss_raw,output_file\n"
        );

        for (int k : kValues) {

            System.out.println("\n--- k = " + k + " ---");

            Data data = Data.create(
                "data/diabetes_train.csv",
                StandardCharsets.UTF_8, ','
            );

            for (String qi : qis) {
                data.getDefinition().setAttributeType(
                    qi,
                    Hierarchy.create(
                        "data/hierarchies/" + qi + ".csv",
                        StandardCharsets.UTF_8, ';'
                    )
                );
            }

            for (String id : new String[]{"encounter_id", "patient_nbr"}) {
                data.getDefinition().setAttributeType(
                    id, AttributeType.IDENTIFYING_ATTRIBUTE
                );
            }

            for (String attribute : new String[]{
                "discharge_disposition_id", "number_inpatient",
                "num_medications", "num_lab_procedures", "readmitted_30d"
            }) {
                data.getDefinition().setAttributeType(
                    attribute, AttributeType.INSENSITIVE_ATTRIBUTE
                );
            }

            ARXConfiguration config = ARXConfiguration.create();
            config.addPrivacyModel(new KAnonymity(k));
            config.setSuppressionLimit(0.05);
            config.setQualityModel(Metric.createLossMetric());

            ARXResult result = new ARXAnonymizer().anonymize(data, config);

            if (!result.isResultAvailable()) {
                System.out.println("Keine Lösung gefunden");

                results.append(k)
                    .append(",no_solution,,,,,,,,,\n");

                continue;
            }

            ARXLattice.ARXNode optimum = result.getGlobalOptimum();
            DataHandle output = result.getOutput(false);

            int suppressed = 0;

            for (int row = 0; row < output.getNumRows(); row++) {
                if (output.isOutlier(row)) {
                    suppressed++;
                }
            }

            int total = output.getNumRows();
            double suppressionPct = 100.0 * suppressed / total;

            int[] levels = new int[qis.length];

            for (int i = 0; i < qis.length; i++) {
                levels[i] = optimum.getGeneralization(qis[i]);
            }

            String informationLoss =
                optimum.getLowestScore().toString();

            Path outputFile = outputDir.resolve(
                "diabetes_train_k" + k + ".csv"
            );

            output.save(outputFile.toString(), ',');

            results.append(k).append(",success,")
                .append(total).append(",")
                .append(suppressed).append(",")
                .append(String.format(
                    Locale.ROOT, "%.4f", suppressionPct
                ));

            for (int level : levels) {
                results.append(",").append(level);
            }

            results.append(",")
                .append(csvEscape(informationLoss))
                .append(",")
                .append(csvEscape(outputFile.toString()))
                .append("\n");

            System.out.println("Anonymisierung erfolgreich");
            System.out.println("Transformation: " +
                Arrays.toString(levels));

            System.out.printf(
                Locale.ROOT,
                "Unterdrückung: %d / %d (%.4f %%)%n",
                suppressed, total, suppressionPct
            );

            System.out.println(
                "Informationsverlust: " +
                informationLoss
            );

            System.out.println("Gespeichert: " + outputFile);
        }

        Path summaryFile = outputDir.resolve("k_experiments.csv");

        Files.writeString(
            summaryFile,
            results.toString(),
            StandardCharsets.UTF_8
        );

        System.out.println(
            "\nErgebnistabelle gespeichert: " + summaryFile
        );
    }

    private static String csvEscape(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
