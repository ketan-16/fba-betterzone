"""A pretend Fitbit Air for the Android emulator, over real Bluetooth messages (needs: pip install "bumble[android]").

It plays a short workout once a phone subscribes to its heart rate:
climbs through all four zones, comes off the wrist, comes back, walks out of range, and comes back again.
"""
import asyncio
import sys

from bumble import data_types
from bumble.core import AdvertisingData
from bumble.device import Device, DeviceConfiguration
from bumble.hci import Address
from bumble.profiles.heart_rate_service import HeartRateService
from bumble.transport import open_transport


def say(text):
    print("BAND", text, flush=True)


async def main():
    async with await open_transport(sys.argv[1] if len(sys.argv) > 1 else "android-netsim") as link:
        config = DeviceConfiguration(name="Fitbit Air", address=Address("F0:F1:F2:F3:F4:F5"))
        band = Device.from_config_with_hci(config, link.source, link.sink)
        service = HeartRateService(
            read_heart_rate_measurement=lambda _: HeartRateService.HeartRateMeasurement(heart_rate=bpm),
            body_sensor_location=HeartRateService.BodySensorLocation.WRIST,
        )
        measurement = service.heart_rate_measurement_characteristic
        band.add_services([service])
        band.advertising_data = bytes(AdvertisingData([
            data_types.CompleteLocalName("Fitbit Air"),
            data_types.IncompleteListOf16BitServiceUUIDs([service.uuid]),
        ]))
        listening = asyncio.Event()
        phone = None

        def subscribed(connection, on, _):
            say("subscribed" if on else "unsubscribed")
            listening.set() if on else listening.clear()

        measurement.on("subscription", subscribed)

        @band.on("connection")
        def connected(connection):
            nonlocal phone
            phone = connection
            say("connected")
            connection.on("disconnection", lambda _: (say("disconnected"), listening.clear()))

        async def beat(value, seconds, worn=True):
            nonlocal bpm
            say(f"{value} bpm" if worn else f"off the wrist, repeating {value} bpm")
            for second in range(seconds):
                bpm = value + second % 2 if worn else value   # A real heart rate never holds still.
                await band.notify_subscribers(measurement)
                await asyncio.sleep(1)

        bpm = 100
        await band.power_on()
        await band.start_advertising(auto_restart=False)
        say("waiting")
        await listening.wait()
        for value in (100, 120, 140, 160):
            await beat(value, 8)
        await beat(161, 40, worn=False)   # A real Fitbit Air repeats its last number, without saying it is off.
        await beat(120, 8)
        say("out of range")
        await phone.disconnect()
        await asyncio.sleep(12)
        await band.start_advertising(auto_restart=True)
        await asyncio.wait_for(listening.wait(), 60)
        await beat(140, 10)
        say("WORKOUT DONE")
        while True:   # Stays around, so disconnecting in the app can be checked too.
            bpm = 281 - bpm   # 140 and 141 in turns
            if listening.is_set():
                await band.notify_subscribers(measurement)
            await asyncio.sleep(1)


asyncio.run(main())
