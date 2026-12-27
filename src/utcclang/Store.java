package utcclang;

import JaCoP.constraints.Constraint;
import JaCoP.core.IntVar;
import utccEnums.CsvWriter;
import utccEnums.LocksC;
import utccEnums.Vars;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 *
 *
 * @author  Misael Viveros Castro
 *  implementacion de la clase StoreGen de Utcc en Jacop Solver.
 * S -Tipo del Store
 * C -Tipo de Constraint
 * I -Tipo de enteros a manejar
 * @version {@value}
 *
 * Implementación del store de jNtcc con JaCoP 3.2.
 *
 * Niveles:
 *   BASE_LEVEL: declaraciones persistentes de variables.
 *   WORK_LEVEL: restricciones de la unidad de tiempo actual.
 *
 * Todas las operaciones que cambian el nivel o el contenido del modelo se
 * ejecutan bajo STORE_LOCK. AtomicReference protege la referencia al modelo,
 * pero no las operaciones realizadas sobre él; por eso se usa también el
 * monitor STORE_LOCK.
 */
public class Store extends StoreGen<JaCoP.core.Store, Constraint, IntVar> {

    private static final int BASE_LEVEL = 1;
    private static final int WORK_LEVEL = 2;

    private static final int DEFAULT_MIN = Integer.MIN_VALUE / 2;
    private static final int DEFAULT_MAX = Integer.MAX_VALUE / 2;

    private static final Object STORE_LOCK = new Object();
    private static final Object TRACE_LOCK = new Object();

    private static final AtomicReference<JaCoP.core.Store> modelStore =
            new AtomicReference<>(new JaCoP.core.Store());

    /* ---------------------------------------------------------------------
       Creación de variables
       --------------------------------------------------------------------- */

    /**
     * Crea una variable no registrada en Ambient. Se conserva este
     * comportamiento para las variables internas usadas por otras clases.
     * Si ya existe, no se crea una segunda copia.
     */
    @Override
    public void creavars(String name) {
        requireName(name);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            if (findIntVariable(store, name) != null) {
                return;
            }

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                new IntVar(store, name, DEFAULT_MIN, DEFAULT_MAX);
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    @Override
    public void creavars(String name, int valinf, int valsup) {
        requireName(name);
        requireRange(valinf, valsup);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            ensureVariableDoesNotExist(store, name);

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                new IntVar(store, name, valinf, valsup);
                registerAmbientIfMissing(name, valinf, valsup);
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    @Override
    public void creavars(String name, int[] values) {
        requireName(name);
        requireValues(values);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            ensureVariableDoesNotExist(store, name);

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                putVariableWithValues(store, name, values);
                registerAmbientIfMissing(name, values);
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    /**
     * Devuelve la variable existente o crea una con el dominio predeterminado.
     * Este método sí registra la variable en Ambient para las trazas.
     */
    @Override
    public IntVar creavarsRetor(String name) {
        requireName(name);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            IntVar existing = findIntVariable(store, name);
            if (existing != null) {
                registerAmbientIfMissing(name);
                return existing;
            }

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                IntVar created = new IntVar(store, name, DEFAULT_MIN, DEFAULT_MAX);
                registerAmbientIfMissing(name);
                return created;
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    @Override
    public IntVar creavarsRetor(String name, int valinf, int valsup) {
        requireName(name);
        requireRange(valinf, valsup);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            ensureVariableDoesNotExist(store, name);

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                IntVar created = new IntVar(store, name, valinf, valsup);
                registerAmbientIfMissing(name, valinf, valsup);
                return created;
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    @Override
    public IntVar creavarsRetor(String name, int... values) {
        requireName(name);
        requireValues(values);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            ensureVariableDoesNotExist(store, name);

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                IntVar created = putVariableWithValues(store, name, values);
                registerAmbientIfMissing(name, values);
                return created;
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    @Override
    public void addvars(IntVar vars) {
        Objects.requireNonNull(vars, "La variable no puede ser null");
        requireName(vars.id);

        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            ensureVariableDoesNotExist(store, vars.id);

            int previousLevel = store.level;
            try {
                store.setLevel(BASE_LEVEL);
                store.putVariable(vars);
            } finally {
                store.setLevel(Math.max(previousLevel, WORK_LEVEL));
            }
        }
    }

    private static IntVar putVariableWithValues(
            JaCoP.core.Store store, String name, int[] values) {

        IntVar variable = new IntVar();
        variable.id = name;
        for (int value : values) {
            variable.addDom(value, value);
        }
        store.putVariable(variable);
        return variable;
    }

    private static IntVar findIntVariable(JaCoP.core.Store store, String name) {
        JaCoP.core.Var found = store.findVariable(name);
        if (found == null) {
            return null;
        }
        if (!(found instanceof IntVar)) {
            throw new IllegalStateException(
                    "La variable " + name + " no es una IntVar de JaCoP"
            );
        }
        return (IntVar) found;
    }

    private static void ensureVariableDoesNotExist(
            JaCoP.core.Store store, String name) {

        if (store.findVariable(name) != null) {
            throw new IllegalArgumentException(
                    "La variable " + name + " ya existe en el store"
            );
        }
    }

    private static void requireName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "El nombre de la variable no puede estar vacío"
            );
        }
    }

    private static void requireRange(int valinf, int valsup) {
        if (valinf > valsup) {
            throw new IllegalArgumentException(
                    "El límite inferior no puede ser mayor que el superior"
            );
        }
    }

    private static void requireValues(int[] values) {
        if (values == null || values.length == 0) {
            throw new IllegalArgumentException(
                    "El dominio debe contener al menos un valor"
            );
        }
    }

    /* ---------------------------------------------------------------------
       Imposición de restricciones y consistencia
       --------------------------------------------------------------------- */

    /**
     * Agrega una restricción al nivel de trabajo, ejecuta la propagación y
     * actualiza la bandera global de consistencia.
     *
     * El valor de retorno puede ignorarse, por lo que los llamadores
     * existentes siguen siendo compatibles.
     */
    public static boolean addConstra(Constraint cons) {
        Objects.requireNonNull(cons, "La restricción no puede ser null");

        synchronized (STORE_LOCK) {
            if (!Store.getsConsistency()) {
                throw new IllegalStateException(
                        "No se pueden agregar restricciones a un store inconsistente"
                );
            }

            JaCoP.core.Store store = getModelStore();
            try {
                store.setLevel(WORK_LEVEL);
                store.impose(cons);

                boolean consistent = store.consistency();
                Store.setsConsistency(consistent);
                return consistent;

            } catch (RuntimeException e) {
                Store.setsConsistency(false);
                throw e;

            } finally {
                synchronized (Planner.lockAsk.get()) {
                    Planner.lockAsk.get().notifyAll();
                }
            }
        }
    }

    /**
     * Variante usada por Tell. Libera el CountDownLatch incluso cuando la
     * imposición falla, para evitar esperas indefinidas.
     */
    public static boolean addConstra(Constraint cons, int lockNum) {
        try {
            return addConstra(cons);
        } finally {
            LocksC.getIdLock(lockNum).getCountDownLock().countDown();
        }
    }

    @Override
    public Boolean isConsistent() {
        synchronized (STORE_LOCK) {
            boolean consistent = getModelStore().consistency();
            Store.setsConsistency(consistent);
            return consistent;
        }
    }

    /* ---------------------------------------------------------------------
       Consulta de guardas
       --------------------------------------------------------------------- */

    /**
     * Devuelve true únicamente cuando la guarda está satisfecha por toda la
     * información actual del store, es decir, cuando es deducible de él.
     * Una guarda falsa o todavía indeterminada devuelve false.
     *
     * JaCoP 3.2 implementa satisfied() para cada restricción sin necesidad de
     * imponer una variable reificada temporal. La consulta, por tanto, no
     * agrega restricciones ni variables auxiliares al modelo.
     */
    public static Boolean validateCons(Constraint cons) {
        Objects.requireNonNull(cons, "La guarda no puede ser null");

        synchronized (STORE_LOCK) {
            if (!Store.getsConsistency()) {
                throw new IllegalStateException(
                        "No se puede consultar una guarda en un store inconsistente"
                );
            }

            JaCoP.core.Store store = getModelStore();
            boolean consistent = store.consistency();
            Store.setsConsistency(consistent);

            if (!consistent) {
                throw new IllegalStateException(
                        "El store dejó de ser consistente durante la propagación"
                );
            }

            return cons.satisfied();
        }
    }

    /* ---------------------------------------------------------------------
       Niveles y acceso al modelo
       --------------------------------------------------------------------- */

    public static void upLevel() {
        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();
            store.setLevel(store.level + 1);
        }
    }

    /**
     * Conservado por compatibilidad; tiene el mismo comportamiento seguro
     * que restoreLevel().
     */
    public static void restoreLevelSin() {
        restoreLevel();
    }

    /**
     * Elimina todos los niveles temporales por encima del nivel base y deja
     * preparado el nivel de trabajo para la siguiente unidad.
     */
    public static void restoreLevel() {
        synchronized (STORE_LOCK) {
            JaCoP.core.Store store = getModelStore();

            for (int level = store.level; level > BASE_LEVEL; level--) {
                store.removeLevel(level);
            }
            store.setLevel(WORK_LEVEL);
        }
    }

    public static int getLevel() {
        synchronized (STORE_LOCK) {
            return getModelStore().level;
        }
    }

    public static JaCoP.core.Store getModelStore() {
        return modelStore.get();
    }

    /**
     * Reemplaza el modelo de JaCoP. El llamador debe reiniciar también los
     * demás componentes de la ejecución para evitar conservar referencias al
     * modelo anterior.
     */
    public void setModelStore(JaCoP.core.Store stStore) {
        Objects.requireNonNull(stStore, "El modelo no puede ser null");
        synchronized (STORE_LOCK) {
            modelStore.set(stStore);
            Store.setsConsistency(true);
        }
    }

    /**
     * Monitor público conservado por compatibilidad con versiones anteriores.
     */
    public static Object getLock() {
        return STORE_LOCK;
    }

    public static void prinVars() {
        synchronized (STORE_LOCK) {
            getModelStore().print();
        }
    }

    protected static int getVarValue(IntVar var) {
        Objects.requireNonNull(var, "La variable no puede ser null");
        synchronized (STORE_LOCK) {
            if (!var.singleton()) {
                throw new IllegalStateException(
                        "La variable " + var.id + " no tiene un valor singleton"
                );
            }
            return var.value();
        }
    }

    public static Store getStore() {
        return new Store();
    }

    /* ---------------------------------------------------------------------
       Registro del ambiente y representación de dominios
       --------------------------------------------------------------------- */

    private static boolean ambientContains(String name) {
        synchronized (AmbientGen.getArrayutcc()) {
            return Ambient.getAmbient().findVars(name);
        }
    }

    private static void registerAmbientIfMissing(String name) {
        if (!ambientContains(name)) {
            Ambient.addVarutcc(name);
        }
    }

    private static void registerAmbientIfMissing(
            String name, int valinf, int valsup) {

        if (!ambientContains(name)) {
            Ambient.addVarutcc(name, valinf, valsup);
        }
    }

    private static void registerAmbientIfMissing(String name, int... values) {
        if (!ambientContains(name)) {
            Ambient.addVarutcc(name, values);
        }
    }

    private static List<String> registeredVariableNames() {
        Set<String> names = new LinkedHashSet<>();
        synchronized (AmbientGen.getArrayutcc()) {
            for (Vars vars : AmbientGen.getArrayutcc()) {
                if (vars != null && vars.varname != null) {
                    names.add(vars.varname);
                }
            }
        }
        return new ArrayList<>(names);
    }

    /**
     * Devuelve el dominio, no un valor singleton. Así se conserva la
     * información parcial propia de un store de NTCC.
     */
    private static String domainOf(String name) {
        synchronized (STORE_LOCK) {
            JaCoP.core.Var variable = getModelStore().findVariable(name);
            if (variable == null) {
                return "<no declarada>";
            }
            if (variable instanceof IntVar) {
                return ((IntVar) variable).dom().toString();
            }
            return variable.toString();
        }
    }

    /* ---------------------------------------------------------------------
       Escritura de trazas
       --------------------------------------------------------------------- */

    public static void writerStoreCsv() throws IOException {
        String nameFile = getFilename() + ".csv";
        List<String> names = registeredVariableNames();

        synchronized (TRACE_LOCK) {
            File file = new File(nameFile);
            boolean writeHeader = !file.exists() || file.length() == 0;

            CsvWriter csvOutput = new CsvWriter(new FileWriter(file, true), ',');
            try {
                if (writeHeader) {
                    csvOutput.write("DateTime");
                    csvOutput.write("UTiempo");
                    for (String name : names) {
                        csvOutput.write(name);
                    }
                    csvOutput.endRecord();
                }

                csvOutput.write(Calendar.getInstance().getTime().toString());
                csvOutput.write(String.valueOf(Planner.getNextUnit()));

                for (String name : names) {
                    csvOutput.write(domainOf(name));
                }
                csvOutput.endRecord();

            } finally {
                csvOutput.close();
            }
        }
    }

    public static void writerStore() throws IOException {
        File file = new File(getFilename());
        List<String> names = registeredVariableNames();

        synchronized (TRACE_LOCK) {
            boolean writeHeader = !file.exists() || file.length() == 0;

            try (PrintWriter output = new PrintWriter(new FileWriter(file, true))) {
                if (writeHeader) {
                    output.println(" *** Avispa Research Group - Misael Viveros Castro *** ");
                    output.println("  *** jNtcc Virtual Machine - Datos del Store *** ");
                }

                output.println("\n Unidad de Tiempo --> " + Planner.getNextUnit()
                        + " Generada... " + Calendar.getInstance().getTime());
                output.println("Procesos activos en la unidad: "
                        + Planner.getPlanner().getnumProce());
                output.println("Numero de procesos completados: "
                        + Planner.getVmpool().getCompletedTaskCount());

                for (String name : names) {
                    output.println(" Varname: " + name
                            + " | Dominio: " + domainOf(name));
                }
                output.println("\n **** Fin de la Unidad **** ");
            }
        }
    }
}
