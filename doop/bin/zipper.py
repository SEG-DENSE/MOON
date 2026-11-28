#!/usr/bin/env python3
import os
from pathlib import Path
import shutil
import sys
import multiprocessing

# This script should be executed from the root directory of Doop.

# ----------------- configuration -------------------------
DOOP = './doop' # './doopOffline'
PRE_ANALYSIS = 'context-insensitive'
APP = 'temp'
SEP = '"\t"'

ZIPPER_CP = ':'.join(['zipper/lib/zipper.jar', 'zipper/lib/guava-23.0.jar'])
ZIPPER_MAIN = 'ptatoolkit.zipper.Main'
ZIPPER_PTA = 'ptatoolkit.zipper.doop.DoopPointsToAnalysis'
ZIPPER_EXPRESS_THRESHOLD = 0.05
ZIPPER_CACHE = 'zipper/cache'
ZIPPER_OUT = 'zipper/out'
THREAD = multiprocessing.cpu_count() // 2 # use multithreading to accelerate Zipper
HEAP_SIZE = '96g'
STACK_SIZE = '4m'
ISEXPRESS = False
DOOP_OUT = 'out'
# ---------------------------------------------------------

RESET = '\033[0m'
YELLOW = '\033[33m'
BOLD = '\033[1m'

def remove_analysis_option(args):
    args = list(args)
    for opt in ["-a", "--analysis", "-id"]:
        if opt in args:
            i = args.index(opt)
            del args[i]  # remove -a / --analysis
            del args[i]  # remove its argument
    return args

def run_pre_analysis(preanalysis_id, initArgs):
    args = list(initArgs)
    args = remove_analysis_option(init_args)
    for opt in ['-a', '--analysis']:
        if opt in args:
            i = args.index(opt)
            del args[i] # delete '-a' or '--analysis'
            del args[i] # delete the analysis argument
    args = [DOOP] + args
    args = args + ['-a', PRE_ANALYSIS]
    args = args + ['--Xzipper-pre']
    args = args + ['--cache']
    args = args + ['--id', preanalysis_id]
    # args = args + ['--input-id', APP+"-facts"]
    # args = args + ['--Xsymlink-input-facts']
    cmd = ' '.join(args)
    print (YELLOW + BOLD + 'Running pre-analysis ...' + RESET)
    print(cmd)
    os.system(cmd)

    ci_analysis_facts = os.path.join(DOOP_OUT, preanalysis_id, 'database')
    app_cache = os.path.join(ZIPPER_CACHE, APP)
    os.makedirs(app_cache, exist_ok=True)
    cache_facts_dir = os.path.join(ZIPPER_CACHE, APP, 'database')
    
    
    
    # if not os.path.exists(cache_facts_dir):
    #     shutil.copytree(ci_analysis_facts, cache_facts_dir)
    # else:
    #     shutil.rmtree(cache_facts_dir)
    #     shutil.copytree(ci_analysis_facts, cache_facts_dir)
    # use symlink instead of copy to save disk space
    if os.path.exists(cache_facts_dir) or os.path.islink(cache_facts_dir):
        if os.path.islink(cache_facts_dir):
            os.unlink(cache_facts_dir)
        else:
            shutil.rmtree(cache_facts_dir)
    os.symlink(Path(ci_analysis_facts).resolve(), Path(cache_facts_dir))
    
def dump_required_doop_results(app, db_dir, dump_dir):
    INPUT = {
        'APP_METHODS': 'Stats_Simple_Application_ReachableMethod',
        'VPT': 'Stats_Simple_InsensVarPointsTo'
    }

    REQUIRED_INPUT = [
        'APP_METHODS', 'ARRAY_LOAD', 'ARRAY_STORE', 'ASSIGN_COMPATIBLE',
        'CALLSITE_IN', 'CALL_EDGE', 'CALL_RETURN_TO', 'DIRECT_SUPER_TYPE',
        'INSTANCE_LOAD', 'INSTANCE_STORE', 'INST_CALL_RECV', 'INST_METHODS',
        'INTERPROCEDURAL_ASSIGN', 'LOCAL_ASSIGN', 'METHOD_MODIFIER',
        'OBJECT_ASSIGN', 'OBJECT_IN', 'OBJ_TYPE', 'PARAMS', 'RET_VARS',
        'SPECIAL_OBJECTS', 'THIS_VAR', 'VAR_IN', 'VAR_TYPE', 'VPT',
    ]

    def dumpDoopResults(db_dir, dump_dir, app, query):
        file_name = INPUT.get(query, query) + '.csv'
        from_path = os.path.join(db_dir, file_name)
        dump_path = os.path.join(dump_dir, '%s.%s' % (app, query))
        from_path = Path(from_path)
        dump_path = Path(dump_path)
        
        # if not os.path.exists(dump_dir):
        #     os.mkdir(dump_dir)
        # shutil.copyfile(from_path, dump_path)
        
        # use symlink instead of copy to save disk space
        if dump_path.exists() or dump_path.is_symlink():
            dump_path.unlink()
        os.symlink(from_path.resolve(), dump_path)
            

    print ('Dumping doop analysis results %s ...' % app)
    for query in REQUIRED_INPUT:
        dumpDoopResults(db_dir, dump_dir, app, query)

    special_objects = set()
    file_name = INPUT.get("SPECIAL_OBJECTS", "SPECIAL_OBJECTS") + ".csv"
    from_path = os.path.join(db_dir, file_name)
    with open(from_path) as f:
        for line in f:
            obj = line.strip()
            special_objects.add(obj)
    # read objects from
    # INSTANCE_LOAD: 1,
    # ARRAY_LOAD: 1,
    # INSTANCE_STORE: 0,
    # ARRAY_STORE: 0,
    # VPT: 0
    # OBJECT_IN: 0,
    # OBJECT_ASSIGN: 0
    all_objects = set()
    for query, idx in [
        ("INSTANCE_LOAD", 1),
        ("ARRAY_LOAD", 1),
        ("INSTANCE_STORE", 0),
        ("ARRAY_STORE", 0),
        ("VPT", 0),
        ("OBJECT_IN", 0),
        ("OBJECT_ASSIGN", 0),
    ]:
        file_name = INPUT.get(query, query) + ".csv"
        from_path = os.path.join(db_dir, file_name)
        with open(from_path) as f:
            for line in f:
                obj = line.split("\t")[idx].strip()
                if obj.startswith("<class "):
                    continue
                all_objects.add(obj)
    print("Total objects before excluding special objects: %d" % len(all_objects))
    all_objects -= special_objects
    print("Total objects after excluding special objects: %d" % len(all_objects))

    # read object from OBJ_TYPE, and exclude these objects from all_objects
    # then the remaining objects in all_objects are the ones that do not have type information
    # and we mannully add type information for these objects in Zipper, as java.lang.Object
    obj_with_type = set()
    file_name = INPUT.get("OBJ_TYPE", "OBJ_TYPE") + ".csv"
    from_path = os.path.join(db_dir, file_name)
    with open(from_path) as f:
        for line in f:
            obj = line.split("\t")[0].strip()
            obj_with_type.add(obj)
    #   specialObjects = Streams.stream(db.query(Query.SPECIAL_OBJECTS))
    #             .map(list -> list.get(0))
    #             .collect(Collectors.toSet());
    # exclude objects with type information from all_objects
    print("Total objects: %d, objects with type information: %d" % (len(all_objects), len(obj_with_type)))

    all_objects -= obj_with_type
    print("Objects without type information: %d" % len(all_objects))
    with open(os.path.join(dump_dir, "%s.%s" % (app, "OBJ_TYPE")), "a+") as f:
        for obj in all_objects:
            f.write("%s\t%s\n" % (obj, "java.lang.Object"))


def runZipper(app, cache_dir, out_dir):
    cmd = 'java -Xmx%s -Xss%s ' % (HEAP_SIZE, STACK_SIZE)
    cmd += ' -cp %s ' % ZIPPER_CP
    cmd += ZIPPER_MAIN
    cmd += ' -sep %s ' % SEP
    cmd += ' -pta %s ' % ZIPPER_PTA
    cmd += ' -app %s ' % app
    cmd += ' -cache %s ' % cache_dir
    cmd += ' -out %s ' % out_dir
    if ISEXPRESS:
        cmd += ' -express %s ' % str(ZIPPER_EXPRESS_THRESHOLD)
        print(YELLOW + BOLD + 'Running Zipper-Express ...' + RESET)
    print("Running Zipper ...")
    cmd += ' -thread %d ' % THREAD
    print(cmd)
    os.system(cmd)

    zipper_file = os.path.join(out_dir, \
        '%s-ZipperPrecisionCriticalMethod.facts' % app)
    return zipper_file

def get_preanalysis_id(APP):
    return APP + "-zipper-ci"
def runMainAnalysis(args, zipper_file):
    args = [DOOP] + args
    args = args + ['--Xzipper', zipper_file]
    args = args + ['--input-id', get_preanalysis_id(APP)]
    args = args + ['--Xsymlink-input-facts']
    
    cmd = ' '.join(args)
    print (YELLOW + BOLD + 'Running main (Zipper-guided) analysis ...' + RESET)
    #print cmd
    os.system(cmd)

def run(args, onlyPre=False):
    if not os.path.exists("zipper"):
        os.mkdir("zipper")
    preanalysis_id = get_preanalysis_id(APP)
    run_pre_analysis(preanalysis_id, args)
    ci_analysis_database = os.path.join(DOOP_OUT, preanalysis_id, 'database')
    dump_required_doop_results(APP, ci_analysis_database, os.path.join(ZIPPER_CACHE, APP))
    zipper_file = runZipper(APP, os.path.join(ZIPPER_CACHE, APP), os.path.join(ZIPPER_OUT, APP))
    if not onlyPre:
        runMainAnalysis(args, zipper_file)
    else:
        print("Only running pre-analysis and skipping main analysis.")


if __name__ == '__main__':
    if len(sys.argv) < 2:
        print("Usage:")
        print("  bin/moon/zipper.py DOOP_ARGS... APP")
        print("  bin/moon/zipper.py DOOP_ARGS... APP isExpress")
        sys.exit(1)
    
    all_args = sys.argv[1:]
    
    onlyPre = False
    if all_args[-1] == "onlyPre":
        onlyPre = True
        all_args = all_args[:-1]  # remove the last argument
    
    if all_args[-1] == 'isExpress':
        ISEXPRESS = True
        all_args = all_args[:-1]
    APP = all_args[-1]
    init_args = all_args[:-1]
    run(init_args, onlyPre)

