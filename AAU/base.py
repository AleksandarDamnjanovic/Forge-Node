'''
*************** Name: AAU
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 26.11.2024.
*************** Location: Kragujevac, Serbia
*************** Description:
                    This is the main part of the project. This file should be executed in order for program to work.
'''

import paho.mqtt.client as mqttClient
from accessories.admin import processAdmin
import time
import ssl
import threading
from threading import Thread
import support
import script
import sys, os
from accessories.ks_logger import logit
from accessories import monitor_tracker
import traceback

wakeupEvent = threading.Event()
lastLoggedFactoryEpoh = None
_restartScheduled = False


def schedule_self_restart():
    global _restartScheduled
    if _restartScheduled:
        return
    _restartScheduled = True

    def _do_restart():
        time.sleep(0.35)
        try:
            for c in list(clients.values()):
                try:
                    c.loop_stop()
                except Exception:
                    pass
                try:
                    c.disconnect()
                except Exception:
                    pass
        except Exception:
            pass
        os.execv(sys.executable, [sys.executable] + sys.argv)

    t = threading.Thread(target=_do_restart, daemon=False)
    t.start()

# 📎 function that does all the work
def rerun(targetNodes=None):
    global lastLoggedFactoryEpoh

    while support.START == True:
        time.sleep(0.005)

    with support.rerunLock:
        support.START = True
        try:
            nowTs = time.monotonic()
            support.factory.clearMessages()
            executedNodes = script.refresh(targetNodes=targetNodes, now=nowTs)
            support.factory.processStreamControls()
            pubIds = support.factory.packMessages(executedNodes=executedNodes)
            support.factory.calculateFactoryEpoh()
            epoh = support.factory.getFactoryEpoh()
            sendMessages(targetPubIds=pubIds)
        finally:
            support.START = False
        if lastLoggedFactoryEpoh != epoh:
            lastLoggedFactoryEpoh = epoh
            logit(f"epoh until next rerun: {epoh}", 0)
        wakeupEvent.set()

        return epoh
        
# 📎 if we get some connection error, we are going to log warning
def on_connect(client, data, flags, returnCode):
    if(returnCode!=0):
        logit(f"Client connection error... return code: {returnCode}", 2)

# 📎 MQTT function that reacts on messages sent by another party to topic that we listen
def on_message(client, data, message):
    try:
        monitor_tracker.record_mqtt_rx(getattr(message, "topic", ""), getattr(message, "payload", b""))
        text = message.payload.decode("utf-8")

        if str(text).__contains__("--no response--") or str(text).startswith("--response--"):
            return
        
        if message.topic== "admin":
            with support.rerunLock:
                mess = processAdmin(text)
            if mess != "":
                client = clients.get(0)
                if client != None:
                    client.publish("admin", mess)
                    monitor_tracker.record_mqtt_tx("admin", mess)
                if "RESTARTING" in mess:
                    schedule_self_restart()
                elif "UPDATED" in mess:
                    rerun()
        else:
            if text.__contains__("\r"):
                text= str(text).replace("\r", " ")

            if text.__contains__("\n"):
                text= str(text).replace("\n", " ")

            while text.__contains__("  "):
                text= str(text).replace("  ", " ")

            text = str(text).strip()
            if text != "":
                __lines= text.split(" ")
                __lines= list(filter(None, __lines))
                __tokens= text.split("_")
                __tokens= list(filter(None, __tokens))

                if len(__tokens) == 0 or __tokens[0]=="I" or __tokens[0]== "Q" or __tokens[0]== "RD":
                    return

                has_ri = any(l.startswith("RI_") for l in __lines)
                has_tl = any(l.startswith("TL_") for l in __lines)

                if has_ri:
                    with support.rerunLock:
                        updated, touchedIds = support.factory.processDelegateWrite(text, message.topic)
                    if updated:
                        targetNodes = [support.factory.getNodeByIndex(i) for i in touchedIds]
                        targetNodes = [n for n in targetNodes if n is not None]
                        rerun(targetNodes=targetNodes if targetNodes else None)

                if has_tl:
                    with support.rerunLock:
                        reply = support.factory.processTelemetry(text, message.topic)
                    if reply != "":
                        targetClient = client
                        for n in support.nodes:
                            if n.getTopic() == message.topic:
                                c = clients.get(n.getNodeIndex())
                                if c != None:
                                    targetClient = c
                                break
                        if targetClient != None:
                            targetClient.publish(message.topic, reply)
                            monitor_tracker.record_mqtt_tx(message.topic, reply)

                if has_ri or has_tl:
                    return

                __result = True
                demandIds = list()
                with support.rerunLock:
                    for l in __lines:
                        res = support.factory.processConfirmation(l)
                        if res == None:
                            continue
                        valid, d = res
                        if valid == False:
                            __result= False
                        if d != -1 and d not in demandIds:
                            demandIds.append(d)
                if demandIds:
                    for dId in demandIds:
                        support.factory.markNodeDue(dId)
                    demandNodes = [support.factory.getNodeByIndex(dId) for dId in demandIds]
                    demandNodes = [n for n in demandNodes if n is not None]
                    rerun(targetNodes=demandNodes if demandNodes else None)

    except Exception as e:
        traceback.print_exc()
        logit(f"--onMessage function-- error message:{e}", 2)

# 📎 this function sends messages from target (or all) publishing nodes to corresponding MQTT topics
def sendMessages(targetPubIds=None):
    if targetPubIds is None:
        iterNodes = [
            n for n in support.nodes
            if n.getType() == "MASTER" or n.getType() == "SHUNT" or n.isBridgeSuperior()
        ]
    else:
        iterNodes = [support.factory.getNodeByIndex(ind) for ind in targetPubIds]
        iterNodes = [
            n for n in iterNodes
            if n is not None and (n.getType() == "MASTER" or n.getType() == "SHUNT" or n.isBridgeSuperior())
        ]

    for n in iterNodes:
        ind = n.getNodeIndex()
        message = support.factory.getMessagesByIndex(ind)
        if len(message)>0:
            message = message[0]
        else:
            continue
        client= clients.get(ind)
        if client == None:
            continue
        try:
            client.publish(n.getTopic(), message)
            monitor_tracker.record_mqtt_tx(n.getTopic(), message)
        except Exception as e:
            logit(f"--sendMessage function-- error message:{e}", 2)

# 📎 the main purpose of this thread is to run indefinitely and execute only nodes whose epoch has elapsed
class running(threading.Thread):
    def __init__(self):
        super().__init__()

    def run(self):
        while True:
            if support.START == False:
                wakeupEvent.clear()
                nowTs = time.monotonic()
                dueNodes = support.factory.getDueNodes(nowTs)
                if dueNodes:
                    rerun(targetNodes=dueNodes)
                nowAfter = time.monotonic()
                if support.factory.getDueNodes(nowAfter):
                    continue
                delay = support.factory.getNextSchedulerDelay(nowAfter)
                wakeupEvent.wait(timeout=delay)
            else:
                time.sleep(0.005)

  # 📎 entry point
if __name__ == "__main__":
    missing_certs = [
        f"{label} ({path})"
        for label, path in (
            ("ca.crt", support.certificate),
            ("broker.key", support.serverKey),
            ("broker.crt", support.serverCertificate),
        )
        if not path or not os.path.isfile(path)
    ]
    if missing_certs:
        msg = "Certificates are not present (" + ", ".join(missing_certs) + "). AAU cannot run without certificates."
        logit(msg, 2)
        print(f"ERROR: {msg}", file=sys.stderr)
        sys.exit(1)

    script.buildAll()
    script.refresh(emit_telemetry=False)
    monitor_tracker.seed_baseline(support.nodes)

    clients = dict()

    adminClient = mqttClient.Client()
    adminClient.on_connect= on_connect
    adminClient.on_message= on_message
    context = ssl._create_unverified_context()
    context.load_verify_locations(cafile=support.certificate)
    adminClient.tls_set_context(context)
    adminClient.tls_insecure_set(True)
    adminClient.username_pw_set(support.user, support.password)
    clients[0] = adminClient
    th = support.communication("admin", adminClient)
    th.start()

    for n in support.nodes:
        if n.getType() == "SLAVE" or n.getType() == "STREAM" or (n.getType() == "BRIDGE" and not n.isBridgeSuperior()):
            continue
        ind = n.getNodeIndex()
        client = mqttClient.Client()
        client.on_connect= on_connect
        client.on_message= on_message
        context = ssl._create_unverified_context()
        context.load_verify_locations(cafile=support.certificate)
        client.tls_set_context(context)
        client.tls_insecure_set(True)
        client.username_pw_set(support.user, support.password)
        clients[ind] = client
        th = support.communication(n.getTopic(), client)
        th.start()

    time.sleep(2)
    run = running()
    run.start()