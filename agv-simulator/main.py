#!/usr/bin/env python3
import os
import sys
from twisted.internet import reactor
from twisted.python import log

from simulator import AGVClientFactory


def main():
    log.startLogging(sys.stdout)

    host = os.environ.get('DISPATCH_SERVER_HOST', 'localhost')
    port = int(os.environ.get('DISPATCH_SERVER_PORT', '9000'))
    num_agvs = int(os.environ.get('AGV_COUNT', '100'))
    start_delay = float(os.environ.get('START_DELAY', '0.1'))

    print(f"Starting AGV Simulator with {num_agvs} AGVs")
    print(f"Connecting to dispatch server at {host}:{port}")

    factory = AGVClientFactory(num_agvs=num_agvs)
    factory.start_agvs(host, port, delay=start_delay)

    reactor.run()


if __name__ == '__main__':
    main()
