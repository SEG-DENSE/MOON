import os 
import argparse
import subprocess

from loadBench import BENCHMARKS
zipper = "ZIPPER"
zippere = "ZIPPERE"
debloaterx = "DEBLOATERX"
conch = "CONCH"
plain = "PLAIN"
moon = "MOON"
moonlight = "MOONLight"
moonb = "MOONb"
csc = "csc"
o2 = "2o"
o3 = "3o"
ci = "ci"





def run_qilin(command, saved_filepath):        
    with open(saved_filepath, "w") as output_file:
        result = subprocess.run(command, shell=True, stdout=output_file, stderr=output_file)
        return result

def construct_arg(sens, app, algo):
    if algo == plain:
        return f"python run.py {sens} {app} -print"
    elif algo == zipper:
        return f"python run.py Z-{sens} {app} -print"
    elif algo == zippere:
        return f"python run.py Ze-{sens} {app} -print"
    elif algo in [debloaterx, conch, moon, moonlight, moonb]:
        return f"python run.py {sens} {app} -print -cd -cda={algo}"
    else:
        raise ValueError(f"Unknown algorithm: {algo}")
    
    
    

def get_sens_and_algo(sens_list, algo_list):
    sens_algo_pairs = []
    ci_or_csc_sens = [c for c in sens_list if c in [ci, csc]]
    for s in ci_or_csc_sens:    
        sens_algo_pairs.extend([(s, plain)])
    # exclude ci and csc from sens_list
    other_sens = [s for s in sens_list if s not in ci_or_csc_sens]
    for sens in other_sens:
        for algo in algo_list:
            sens_algo_pairs.append((sens, algo))
    
    return sens_algo_pairs
def run(args):
    dir_name = args.dir
    sens_list = args.sens
    algo_list = args.algos
    projs = args.projs
    os.makedirs(dir_name, exist_ok=True)


    
    
    sens_and_algo = get_sens_and_algo(sens_list, algo_list)
    total_runs = len(BENCHMARKS) * len(sens_and_algo)
    total_counter = 0

    for app_idx, app in enumerate(BENCHMARKS):
        if len(projs) > 0 and app not in projs:
            continue

        for sen_algo_idx, (sens, algo) in enumerate(sens_and_algo):
            total_counter += 1

            
            if algo == plain and sens == csc:
                run_id = f"{app}_{csc}_{ci}"
            else:
                run_id = f"{app}_{algo}_{sens}"
            
            progress_id = f"A:{app_idx+1}/{len(BENCHMARKS)}|S:{sen_algo_idx+1}/{len(sens_and_algo)}|T:{total_counter}/{total_runs}"
            progress_id += "\t" + run_id
            
            saved_filepath = f"./{dir_name}/{run_id}.txt"
            if os.path.exists(saved_filepath):
                print(f"Skip for EXISTING: {progress_id}")
                continue
            import time
            print(f"NowTime: {time.strftime('%m-%d %H:%M')} Running:  {progress_id}")
            
            command = construct_arg(sens, app, algo)
            result = run_qilin(command, saved_filepath)
                

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Run Qilin experiments.")
    parser.add_argument("--projs", type=str, nargs="+", default=[], help="List of projects to run. If empty, run all.")
    parser.add_argument(
        "--dir", type=str, default="result", help="Directory name to save experiment results."
    )
    # add the sens list to be run
    all_sens = [ci, csc, o2, o3]
    parser.add_argument("--sens", type=str, nargs="+", default=all_sens, choices=all_sens, help="List of sensitivity levels to run.")
    # add the algo list to be run
    all_algos = [plain, zipper, zippere, debloaterx, conch, moon, moonlight, moonb]
    parser.add_argument(
        "--algos",
        type=str,
        nargs="+",
        default=all_algos,
        choices=all_algos,
        help="List of selective context sensitivity approaches to run.",
    )
    args = parser.parse_args()

    # print args for check
    print("Check Arguments: (Press Enter to continue)")
    input(args)
    run(args)
    


